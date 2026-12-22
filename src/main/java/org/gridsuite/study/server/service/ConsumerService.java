/**
 * Copyright (c) 2022, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.util.Strings;
import org.gridsuite.study.server.StudyConstants;
import org.gridsuite.study.server.dto.*;
import org.gridsuite.study.server.dto.ReferenceAttributes.ReferenceType;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.caseimport.CaseImportReceiver;
import org.gridsuite.study.server.dto.computation.ComputationParameterUUIDs;
import org.gridsuite.study.server.dto.modification.NetworkModificationResult;
import org.gridsuite.study.server.dto.networkexport.ExportNetworkStatus;
import org.gridsuite.study.server.dto.networkexport.NetworkExportReceiver;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.gridsuite.study.server.dto.workflow.RerunLoadFlowInfos;
import org.gridsuite.study.server.dto.workflow.WorkflowType;
import org.gridsuite.study.server.networkmodificationtree.dto.BuildStatus;
import org.gridsuite.study.server.networkmodificationtree.dto.NodeBuildStatus;
import org.gridsuite.study.server.nodeactivity.BatchActionType;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.service.common.ComputationParametersService;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.loadflow.LoadFlowService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.gridsuite.study.server.StudyConstants.*;
import static org.gridsuite.study.server.dto.ComputationType.*;
import static org.gridsuite.study.server.nodeactivity.NodeActivityType.BUILD;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */
@Service
public class ConsumerService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConsumerService.class);

    private static final String RESULT_UUID = "resultUuid";
    private static final String NETWORK_UUID = "networkUuid";
    private static final String NETWORK_ID = "networkId";
    private static final String HEADER_CASE_FORMAT = "caseFormat";
    private static final String HEADER_CASE_NAME = "caseName";
    private static final String HEADER_WITH_RATIO_TAP_CHANGERS = "withRatioTapChangers";
    private static final String HEADER_ERROR_MESSAGE = "errorMessage";
    private static final String HEADER_EXPORT_UUID = "exportUuid";
    private static final String HEADER_ONLY_METADATA = "onlyMetadata";
    private static final String NETWORK_EXPORT_FAILED_DEFAULT_MESSAGE = "Network export failed";

    private final ObjectMapper objectMapper;

    private final NotificationService notificationService;
    private final StudyService studyService;
    private final CaseService caseService;
    private final LoadFlowRestService loadFlowRestService;
    private final NetworkModificationTreeService networkModificationTreeService;
    private final StudyConfigService studyConfigService;
    private final RootNetworkNodeInfoService rootNetworkNodeInfoService;
    private final RootNetworkService rootNetworkService;
    private final DirectoryService directoryService;
    private final ComputationParametersService computationParametersService;
    private final UserAdminService userAdminService;
    private final LoadFlowService loadFlowService;
    private final NodeActivityRunnerService nodeActivityRunnerService;
    private final WorkspaceService workspaceService;
    private final NetworkModificationService networkModificationService;
    private final StudyRootNetworkService studyRootNetworkService;

    @Value("${study.enable-operation-quotas}")
    private boolean shouldCheckOperationQuotas;

    public ConsumerService(ObjectMapper objectMapper,
                           NotificationService notificationService,
                           StudyService studyService,
                           CaseService caseService,
                           LoadFlowRestService loadFlowRestService,
                           NetworkModificationTreeService networkModificationTreeService,
                           StudyConfigService studyConfigService,
                           RootNetworkNodeInfoService rootNetworkNodeInfoService,
                           RootNetworkService rootNetworkService,
                           DirectoryService directoryService,
                           ComputationParametersService computationParametersService,
                           UserAdminService userAdminService,
                           LoadFlowService loadFlowService,
                           NodeActivityRunnerService nodeActivityRunnerService,
                           WorkspaceService workspaceService,
                           NetworkModificationService networkModificationService,
                           StudyRootNetworkService studyRootNetworkService) {
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
        this.studyService = studyService;
        this.caseService = caseService;
        this.loadFlowRestService = loadFlowRestService;
        this.networkModificationTreeService = networkModificationTreeService;
        this.studyConfigService = studyConfigService;
        this.rootNetworkNodeInfoService = rootNetworkNodeInfoService;
        this.rootNetworkService = rootNetworkService;
        this.directoryService = directoryService;
        this.computationParametersService = computationParametersService;
        this.userAdminService = userAdminService;
        this.loadFlowService = loadFlowService;
        this.nodeActivityRunnerService = nodeActivityRunnerService;
        this.workspaceService = workspaceService;
        this.networkModificationService = networkModificationService;
        this.studyRootNetworkService = studyRootNetworkService;
    }

    @Bean
    public Consumer<Message<NetworkModificationResult>> consumeBuildResult() {
        return message -> {
            String receiver = message.getHeaders().get(HEADER_RECEIVER, String.class);
            if (receiver != null) {
                try {
                    handleBuildResult(objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8),
                        NodeReceiver.class), message);
                } catch (JsonProcessingException e) {
                    LOGGER.error(e.toString());
                }
            }
        };
    }

    private void handleBuildResult(NodeReceiver receiverObj, Message<NetworkModificationResult> message) throws JsonProcessingException {
        UUID nodeUuid = receiverObj.getNodeUuid();
        UUID rootNetworkUuid = receiverObj.getRootNetworkUuid();
        Optional<RerunLoadFlowInfos> rerunLoadFlowInfos = getRerunLoadFlowInfos(message);
        UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(nodeUuid);

        studyService.handleBuildSuccess(studyUuid, nodeUuid, rootNetworkUuid, message.getPayload());

        if (rerunLoadFlowInfos.isPresent()) {
            RerunLoadFlowInfos workflowInfos = rerunLoadFlowInfos.get();
            loadFlowService.sendLoadflowRequestWorflow(studyUuid, nodeUuid, rootNetworkUuid, workflowInfos.getLoadflowResultUuid(),
                workflowInfos.isWithRatioTapChangers(), workflowInfos.getUserId(), workflowInfos.getQuotaId());
        } else {
            // a rerun's loadflow removes the activity when its own result arrives
            nodeActivityRunnerService.removeActivities(studyUuid, rootNetworkUuid, List.of(nodeUuid));
        }
    }

    private Optional<RerunLoadFlowInfos> getRerunLoadFlowInfos(Message<?> message) throws JsonProcessingException {
        String workflowTypeStr = message.getHeaders().get(HEADER_WORKFLOW_TYPE, String.class);
        String workflowInfosStr = message.getHeaders().get(HEADER_WORKFLOW_INFOS, String.class);
        if (workflowTypeStr == null || workflowInfosStr == null
            || !WorkflowType.RERUN_LOAD_FLOW.equals(WorkflowType.valueOf(workflowTypeStr))) {
            return Optional.empty();
        }
        return Optional.of(objectMapper.readValue(URLDecoder.decode(workflowInfosStr, StandardCharsets.UTF_8), RerunLoadFlowInfos.class));
    }

    @Bean
    @SuppressWarnings("checkstyle:LambdaBodyLength")
    public Consumer<Message<String>> consumeBuildStopped() {
        return message -> {
            String receiver = message.getHeaders().get(HEADER_RECEIVER, String.class);
            if (receiver != null) {
                NodeReceiver receiverObj;
                try {
                    receiverObj = objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8),
                        NodeReceiver.class);

                    LOGGER.info("Build stopped for node '{}'", receiverObj.getNodeUuid());

                    networkModificationTreeService.updateNodeBuildStatus(receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), NodeBuildStatus.from(BuildStatus.NOT_BUILT));

                    // send notification
                    UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());
                    notificationService.emitStudyChanged(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), NotificationService.UPDATE_TYPE_BUILD_CANCELLED);
                    handleBuildCanceledOrFailedWorkflow(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), message);
                } catch (JsonProcessingException e) {
                    LOGGER.error(e.toString());
                }
            }
        };
    }

    @Bean
    @SuppressWarnings("checkstyle:LambdaBodyLength")
    public Consumer<Message<String>> consumeBuildFailed() {
        return message -> {
            String receiver = message.getHeaders().get(HEADER_RECEIVER, String.class);
            if (receiver != null) {
                NodeReceiver receiverObj;
                try {
                    receiverObj = objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8),
                        NodeReceiver.class);

                    LOGGER.info("Build failed for node '{}'", receiverObj.getNodeUuid());

                    networkModificationTreeService.updateNodeBuildStatus(receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), NodeBuildStatus.from(BuildStatus.NOT_BUILT));

                    // send notification
                    UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());
                    notificationService.emitNodeBuildFailed(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), message.getHeaders().get(StudyConstants.HEADER_ERROR_MESSAGE,
                            String.class));
                    handleBuildCanceledOrFailedWorkflow(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), message);
                } catch (JsonProcessingException e) {
                    LOGGER.error(e.toString());
                }
            }
        };
    }

    private void handleBuildCanceledOrFailedWorkflow(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, Message<String> message) throws JsonProcessingException {
        Optional<RerunLoadFlowInfos> rerunLoadFlowInfos = getRerunLoadFlowInfos(message);
        // the rerun's build failed or was canceled, so no loadflow will follow to remove the activity nor release the quota
        rerunLoadFlowInfos.ifPresent(infos -> {
            userAdminService.releaseQuotaId(infos.getUserId(), infos.getQuotaId());
            loadFlowService.deleteLoadflowResult(studyUuid, nodeUuid, rootNetworkUuid, infos.getLoadflowResultUuid());
        });
        nodeActivityRunnerService.removeActivities(studyUuid, rootNetworkUuid, List.of(nodeUuid));
    }

    @Bean
    @SuppressWarnings("checkstyle:LambdaBodyLength")
    public Consumer<Message<String>> consumeCaseImportSucceeded() {
        return message -> {
            Object receiverHeader = message.getHeaders().get(HEADER_RECEIVER);
            UUID networkUuid = UUID.fromString(message.getHeaders().get(NETWORK_UUID, String.class));
            String networkId = message.getHeaders().get(NETWORK_ID, String.class);
            String caseFormat = message.getHeaders().get(HEADER_CASE_FORMAT, String.class);
            String caseName = message.getHeaders().get(HEADER_CASE_NAME, String.class);
            Map<String, Object> rawParameters = message.getHeaders().get(HEADER_IMPORT_PARAMETERS, Map.class);

            if (receiverHeader != null) {
                CaseImportReceiver receiver;
                try {
                    receiver = objectMapper.readValue(URLDecoder.decode(receiverHeader.toString(), StandardCharsets.UTF_8), CaseImportReceiver.class);
                } catch (JsonProcessingException e) {
                    LOGGER.error("Error while parsing CaseImportReceiver data", e);
                    return;
                }

                handleConsumeCaseImportSucceeded(receiver, networkUuid, networkId, caseName, caseFormat, rawParameters);
            }
        };
    }

    private void handleConsumeCaseImportSucceeded(CaseImportReceiver receiver, UUID networkUuid, String networkId, String caseName, String caseFormat, Map<String, Object> importParameters) {
        UUID caseUuid = receiver.getCaseUuid();
        UUID studyUuid = receiver.getStudyUuid();
        String userId = receiver.getUserId();
        Long startTime = receiver.getStartTime();
        UUID importReportUuid = receiver.getReportUuid();
        UUID rootNetworkUuid = receiver.getRootNetworkUuid();
        CaseImportAction caseImportAction = receiver.getCaseImportAction();

        CaseInfos caseInfos = new CaseInfos(caseUuid, receiver.getOriginalCaseUuid(), caseName, caseFormat);
        NetworkInfos networkInfos = new NetworkInfos(networkUuid, networkId);
        boolean importSucceeded = false;
        try {
            switch (caseImportAction) {
                case STUDY_CREATION ->
                    insertStudy(studyUuid, userId, networkInfos, caseInfos, importParameters, importReportUuid,
                        studyService.getStudyInitialization(studyUuid));
                case ROOT_NETWORK_CREATION -> studyRootNetworkService.createRootNetwork(studyUuid, RootNetworkInfos.builder()
                    .id(rootNetworkUuid)
                    .caseInfos(caseInfos)
                    .reportUuid(importReportUuid)
                    .networkInfos(networkInfos)
                    .importParameters(importParameters)
                    .build());
                case NETWORK_RECREATION -> studyService.updateNetwork(studyUuid, rootNetworkUuid, networkInfos, userId);
                case ROOT_NETWORK_MODIFICATION -> studyRootNetworkService.modifyRootNetwork(studyUuid, RootNetworkInfos.builder()
                    .id(rootNetworkUuid)
                    .networkInfos(networkInfos)
                    .caseInfos(caseInfos)
                    .importParameters(importParameters)
                    .reportUuid(importReportUuid)
                    .build(), userId);
            }
            importSucceeded = true;
            caseService.disableCaseExpiration(caseUuid);
        } catch (Exception e) {
            LOGGER.error("Error while importing case", e);
            if (caseImportAction == CaseImportAction.STUDY_CREATION && !importSucceeded) {
                try {
                    studyService.deleteStudyAfterCreationFailure(studyUuid, userId);
                } catch (Exception cleanupException) {
                    LOGGER.error("Error while compensating failed study creation", cleanupException);
                }
                notificationService.emitStudyCreationError(studyUuid, userId, e.getMessage());
            }
        } finally {
            // if studyEntity is already existing, we don't delete anything in the end of the process
            if (caseImportAction == CaseImportAction.STUDY_CREATION) {
                studyService.deleteStudyIfNotCreationInProgress(studyUuid, userId);
            }
            if (caseImportAction == CaseImportAction.ROOT_NETWORK_MODIFICATION) {
                removeReimportCaseActivity(studyUuid, rootNetworkUuid);
            }
            LOGGER.trace("{} for study uuid '{}' : {} seconds", caseImportAction.getLabel(), studyUuid,
                TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime));
        }
    }

    private void insertStudy(UUID studyUuid, String userId, NetworkInfos networkInfos, CaseInfos caseInfos,
                             Map<String, Object> importParameters, UUID importReportUuid, StudyInitialization studyInitialization) {
        UserProfileInfos userProfileInfos = studyService.getUserProfile(userId);
        UUID loadflowParametersUuid = studyInitialization.loadflowParametersUuid();
        List<org.gridsuite.study.server.dto.modification.ModificationInfo> modificationInfos = studyInitialization.modificationInfos();

        List<ComputationType> parametersToExcludeInDefaultInitialization = loadflowParametersUuid != null ? List.of(LOAD_FLOW) : List.of();
        ComputationParameterUUIDs computationParameterUUIDs = computationParametersService.createDefaultComputationParameters(userId, userProfileInfos, parametersToExcludeInDefaultInitialization);
        UUID networkVisualizationParametersUuid = studyConfigService.createDefaultNetworkVisualizationParameters(userId, userProfileInfos);
        UUID spreadsheetConfigCollectionUuid = studyConfigService.createDefaultSpreadsheetConfigCollection(userId, userProfileInfos);
        UUID workspacesConfigUuid = workspaceService.createWorkspacesConfig(userProfileInfos);

        boolean emitStudyFinishedNotificationOnInsert = loadflowParametersUuid == null && modificationInfos == null;
        studyService.insertStudy(studyUuid, userId, networkInfos, caseInfos, computationParameterUUIDs,
            networkVisualizationParametersUuid, spreadsheetConfigCollectionUuid, workspacesConfigUuid,
            importParameters, importReportUuid, emitStudyFinishedNotificationOnInsert);
        if (loadflowParametersUuid != null) {
            UUID duplicatedLoadflowParametersUuid = loadFlowRestService.duplicateParameters(loadflowParametersUuid);
            Objects.requireNonNull(duplicatedLoadflowParametersUuid, "Duplicated load flow parameters UUID must not be null");
            studyService.setLoadFlowParametersUuid(studyUuid, duplicatedLoadflowParametersUuid);
        }
        if (modificationInfos != null && !modificationInfos.isEmpty()) {
            networkModificationService.initializeStudyModifications(studyUuid, modificationInfos, userId);
        }
        if (!emitStudyFinishedNotificationOnInsert) {
            notificationService.emitStudyCreationFinished(studyUuid, userId);
        }
    }

    @Bean
    @SuppressWarnings("checkstyle:LambdaBodyLength")
    public Consumer<Message<String>> consumeCaseImportFailed() {
        return message -> {
            Object receiverHeader = message.getHeaders().get(HEADER_RECEIVER);
            Object errorMessage = message.getHeaders().get(StudyConstants.HEADER_ERROR_MESSAGE);
            // String longer than 1024 bytes are converted to com.rabbitmq.client.LongString (https://docs.spring.io/spring-amqp/docs/3.0.0/reference/html/#message-properties-converters)
            String errorMessageStr = errorMessage != null ? errorMessage.toString() : null;

            if (receiverHeader != null) {
                CaseImportReceiver receiver;
                try {
                    receiver = objectMapper.readValue(URLDecoder.decode(receiverHeader.toString(), StandardCharsets.UTF_8),
                        CaseImportReceiver.class);
                    UUID studyUuid = receiver.getStudyUuid();
                    String userId = receiver.getUserId();

                    if (receiver.getCaseImportAction() == CaseImportAction.STUDY_CREATION) {
                        studyService.deleteStudyIfNotCreationInProgress(studyUuid, userId);
                        notificationService.emitStudyCreationError(studyUuid, userId, errorMessageStr);
                    } else {
                        handleRootNetworkImportFailed(receiver, errorMessageStr);
                    }
                } catch (Exception e) {
                    LOGGER.error(e.toString(), e);
                }
            }
        };
    }

    /** A case import that was not a study creation: whatever it was doing to the root network is undone. */
    private void handleRootNetworkImportFailed(CaseImportReceiver receiver, String errorMessage) {
        if (receiver.getCaseImportAction() == CaseImportAction.ROOT_NETWORK_CREATION) {
            studyService.deleteRootNetworkRequest(receiver.getRootNetworkUuid());
        }
        if (receiver.getCaseImportAction() == CaseImportAction.ROOT_NETWORK_MODIFICATION) {
            removeReimportCaseActivity(receiver.getStudyUuid(), receiver.getRootNetworkUuid());
        }
        if (receiver.getCaseImportAction() == CaseImportAction.NETWORK_RECREATION) {
            rootNetworkService.updateNetworkLoadStatus(receiver.getRootNetworkUuid(), RootNetworkLoadStatus.UNLOADED);
        }
        notificationService.emitRootNetworksUpdateFailed(receiver.getStudyUuid(), errorMessage);
    }

    private void removeReimportCaseActivity(UUID studyUuid, UUID rootNetworkUuid) {
        UUID rootNodeUuid = networkModificationTreeService.getStudyRootNodeUuid(studyUuid);
        nodeActivityRunnerService.removeActivities(studyUuid, rootNetworkUuid, List.of(rootNodeUuid));
    }

    /**
     * processes the error message from the computation microservice and uses its data to notify the front
     */
    public void consumeCalculationFailed(Message<String> msg, ComputationType computationType) {
        String receiver = msg.getHeaders().get(HEADER_RECEIVER, String.class);
        String errorMessage = msg.getHeaders().get(StudyConstants.HEADER_ERROR_MESSAGE, String.class);
        String userId = msg.getHeaders().get(HEADER_USER_ID, String.class);
        UUID resultUuid = getResultUuid(msg);

        // free quota if all necessary headers are available
        releaseQuotaFromHeaders(msg, computationType);

        if (!Strings.isBlank(receiver)) {
            NodeReceiver receiverObj = null;
            try {
                receiverObj = objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8), NodeReceiver.class);

                LOGGER.info("{} failed for node '{}' with error message: {}", computationType.getLabel(), receiverObj.getNodeUuid(), errorMessage);

                // delete computation results from the databases
                // ==> will probably be removed soon because it prevents the front from recovering the resultId ; or 'null' parameter will be replaced by null like in VOLTAGE_INITIALIZATION
                rootNetworkNodeInfoService.updateComputationResultUuid(receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), resultUuid, computationType);
            } catch (JsonProcessingException e) {
                LOGGER.error(e.toString());
            } finally {
                if (receiverObj != null) {
                    UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());
                    removeComputationActivity(studyUuid, receiverObj);

                    // send notification for failed computation
                    notificationService.emitStudyError(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), computationType.getUpdateFailedType(), errorMessage, userId);
                }
            }
        }
    }

    private static UUID getResultUuid(Message<String> msg) {
        String value = msg.getHeaders().get(RESULT_UUID, String.class);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            LOGGER.warn("Invalid result uuid '{}' in message headers", value);
            return null;
        }
    }

    /**
     * Systematically releases the quota when user id and result uuid headers are available.
     */
    private void releaseQuotaFromHeaders(Message<String> msg, ComputationType computationType) {
        UUID resultUuid = getResultUuid(msg);
        String userId = msg.getHeaders().get(HEADER_USER_ID, String.class);
        if (userId != null && resultUuid != null) {
            handleQuotaEnd(computationType, userId, resultUuid);
        }
    }

    private void handleQuotaEnd(ComputationType computationType, String userId, UUID resultUuid) {
        try {
            QuotaType quotaType = QuotaType.mapFromComputationType(computationType);
            if (!shouldCheckOperationQuotas || quotaType == null) {
                return;
            }
            /* Todo: it's a temporary workaround to make sure we release the quota even if we get here before the quota
                is not registered yet. It can sometime happen with a fast computation (race condition).
                delete this retry when we can make sure that the quota is available at this point */
            if (userAdminService.releaseQuota(userId, resultUuid)) {
                notificationService.emitQuotaChange(userId, quotaType);
            } else {
                CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS).execute(() -> {
                    LOGGER.warn("Retrying to release quota for user {} and result {}, first attempted failed", userId, resultUuid);
                    if (userAdminService.releaseQuota(userId, resultUuid)) {
                        notificationService.emitQuotaChange(userId, quotaType);
                        LOGGER.info("Release of quota for user {} and result {} succeeded after one retry", userId, resultUuid);
                    } else {
                        LOGGER.warn("Release of quota for user {} and result {} failed even after one delayed retry", userId, resultUuid);
                    }
                });
            }
        } catch (Exception e) {
            LOGGER.warn("Release of quota for user {} and result {} failed", userId, resultUuid, e);
        }
    }

    public void consumeCalculationStopped(Message<String> msg, ComputationType computationType) {
        // free quota if all necessary headers are available
        releaseQuotaFromHeaders(msg, computationType);

        String receiver = msg.getHeaders().get(HEADER_RECEIVER, String.class);
        if (!Strings.isBlank(receiver)) {
            NodeReceiver receiverObj = null;
            UUID studyUuid = null;
            try {
                receiverObj = objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8), NodeReceiver.class);
                studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());

                // delete computation results from the database
                rootNetworkNodeInfoService.updateComputationResultUuid(receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), null, computationType);
                // send notification for stopped computation
                notificationService.emitStudyChanged(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), computationType.getUpdateStatusType());

                LOGGER.info("{} stopped for node '{}'", computationType.getLabel(), receiverObj.getNodeUuid());
            } catch (JsonProcessingException e) {
                LOGGER.error(e.toString());
            } finally {
                if (receiverObj != null) {
                    removeComputationActivity(studyUuid, receiverObj);
                }
            }
        }
    }

    public void consumeCalculationCancelFailed(Message<String> msg, ComputationType computationType, String updateType) {
        String receiver = msg.getHeaders().get(HEADER_RECEIVER, String.class);
        if (!Strings.isBlank(receiver)) {
            NodeReceiver receiverObj;
            try {
                receiverObj = objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8), NodeReceiver.class);
                UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());
                String errorMessage = msg.getHeaders().get(HEADER_MESSAGE, String.class);
                String userId = msg.getHeaders().get(HEADER_USER_ID, String.class);
                // send notification for cancel computation fail
                notificationService.emitStudyError(
                    studyUuid,
                    receiverObj.getNodeUuid(),
                    receiverObj.getRootNetworkUuid(),
                    updateType,
                    errorMessage,
                    userId
                );
                LOGGER.info("{} cancellation could not be stopped for node '{}'", computationType.getLabel(), receiverObj.getNodeUuid());
            } catch (JsonProcessingException e) {
                LOGGER.error(e.toString());
            }
        }
    }

    private void removeComputationActivity(UUID studyUuid, NodeReceiver receiverObj) {
        nodeActivityRunnerService.removeActivities(studyUuid, receiverObj.getRootNetworkUuid(), List.of(receiverObj.getNodeUuid()));
    }

    public void consumeCalculationDebug(Message<String> msg, ComputationType computationType) {
        Optional.ofNullable(msg.getHeaders().get(RESULT_UUID, String.class))
            .map(UUID::fromString)
            .ifPresent(resultUuid -> getNodeReceiver(msg).ifPresent(receiverObj -> {
                UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());

                String errorMessage = (String) msg.getHeaders().get(HEADER_ERROR_MESSAGE);
                String userId = (String) msg.getHeaders().get(HEADER_USER_ID);
                notificationService.emitComputationDebugFileStatus(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), computationType, userId, resultUuid, errorMessage);
            }));
    }

    @SuppressWarnings("checkstyle:LambdaBodyLength")
    public void consumeCalculationResult(Message<String> msg, ComputationType computationType) {
        // free quota if all necessary headers are available
        releaseQuotaFromHeaders(msg, computationType);

        Optional.ofNullable(getResultUuid(msg))
            .ifPresent(resultUuid -> getNodeReceiver(msg).ifPresent(receiverObj -> {
                LOGGER.info("{} result '{}' available for node '{}'",
                    computationType.getLabel(),
                    resultUuid,
                    receiverObj.getNodeUuid());
                String userId = msg.getHeaders().get(HEADER_USER_ID, String.class);

                // update DB
                if (computationType == LOAD_FLOW) {
                    Boolean withRatioTapChangers = msg.getHeaders().get(HEADER_WITH_RATIO_TAP_CHANGERS, Boolean.class);
                    rootNetworkNodeInfoService.updateLoadflowResultUuid(receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), resultUuid, withRatioTapChangers);
                } else {
                    rootNetworkNodeInfoService.updateComputationResultUuid(receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), resultUuid, computationType);
                }

                UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());
                removeComputationActivity(studyUuid, receiverObj);

                if (computationType == LOAD_FLOW) {
                    handleLoadFlowSuccess(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), resultUuid, userId);
                }

                // send notifications
                notificationService.emitStudyChanged(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), computationType.getUpdateStatusType());
                notificationService.emitStudyChanged(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), computationType.getUpdateResultType());
            }));
    }

    public void consumeCalculationRunning(Message<String> msg, ComputationType computationType) {
        getNodeReceiver(msg).ifPresent(receiverObj -> {
            UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(receiverObj.getNodeUuid());
            notificationService.emitStudyChanged(studyUuid, receiverObj.getNodeUuid(), receiverObj.getRootNetworkUuid(), computationType.getUpdateStatusType());
        });
    }

    private void handleLoadFlowSuccess(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, UUID resultUuid, String userId) {
        // Build 1st level children if loadflow is converged, and node is a security type
        if (userId != null && networkModificationTreeService.isSecurityNode(nodeUuid)) {
            LoadFlowStatus loadFlowStatus = loadFlowRestService.getLoadFlowStatus(resultUuid);
            if (loadFlowStatus == LoadFlowStatus.CONVERGED) {
                List<UUID> childrenToBuild = studyService.getFirstLevelChildrenToBuild(studyUuid, nodeUuid, rootNetworkUuid, userId);
                nodeActivityRunnerService.runWith(BUILD, studyUuid, rootNetworkUuid, childrenToBuild,
                    () -> networkModificationService.buildNodes(studyUuid, childrenToBuild, rootNetworkUuid, userId));
            }
        }
    }

    Optional<NodeReceiver> getNodeReceiver(Message<String> msg) {
        String receiver = msg.getHeaders().get(HEADER_RECEIVER, String.class);
        if (Strings.isBlank(receiver)) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(URLDecoder.decode(receiver, StandardCharsets.UTF_8), NodeReceiver.class));
        } catch (JsonProcessingException e) {
            LOGGER.error(e.toString());
            return Optional.empty();
        }
    }

    Optional<UUID> getStudyUuid(Message<String> msg) {
        Optional<NodeReceiver> receiverObj = getNodeReceiver(msg);
        return receiverObj.map(r -> networkModificationTreeService.getStudyUuidForNodeId(r.getNodeUuid()));
    }

    @Bean
    public Consumer<Message<String>> consumeDsDebug() {
        return message -> consumeCalculationDebug(message, DYNAMIC_SIMULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDsResult() {
        return message -> consumeCalculationResult(message, DYNAMIC_SIMULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDsRunning() {
        return message -> consumeCalculationRunning(message, DYNAMIC_SIMULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDsStopped() {
        return message -> consumeCalculationStopped(message, DYNAMIC_SIMULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDsFailed() {
        return message -> consumeCalculationFailed(message, DYNAMIC_SIMULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDsaDebug() {
        return message -> consumeCalculationDebug(message, DYNAMIC_SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeDsaResult() {
        return message -> consumeCalculationResult(message, DYNAMIC_SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeDsaRunning() {
        return message -> consumeCalculationRunning(message, DYNAMIC_SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeDsaStopped() {
        return message -> consumeCalculationStopped(message, DYNAMIC_SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeDsaFailed() {
        return message -> consumeCalculationFailed(message, DYNAMIC_SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeDmcDebug() {
        return message -> consumeCalculationDebug(message, DYNAMIC_MARGIN_CALCULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDmcResult() {
        return message -> consumeCalculationResult(message, DYNAMIC_MARGIN_CALCULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDmcRunning() {
        return message -> consumeCalculationRunning(message, DYNAMIC_MARGIN_CALCULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDmcStopped() {
        return message -> consumeCalculationStopped(message, DYNAMIC_MARGIN_CALCULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeDmcFailed() {
        return message -> consumeCalculationFailed(message, DYNAMIC_MARGIN_CALCULATION);
    }

    @Bean
    public Consumer<Message<String>> consumeSaResult() {
        return message -> consumeCalculationResult(message, SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSaRunning() {
        return message -> consumeCalculationRunning(message, SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSaStopped() {
        return message -> consumeCalculationStopped(message, SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSaFailed() {
        return message -> consumeCalculationFailed(message, SECURITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSensitivityAnalysisResult() {
        return message -> consumeCalculationResult(message, SENSITIVITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSensitivityAnalysisRunning() {
        return message -> consumeCalculationRunning(message, SENSITIVITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSensitivityAnalysisStopped() {
        return message -> consumeCalculationStopped(message, SENSITIVITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeSensitivityAnalysisFailed() {
        return message -> consumeCalculationFailed(message, SENSITIVITY_ANALYSIS);
    }

    @Bean
    public Consumer<Message<String>> consumeLoadFlowResult() {
        return message -> consumeCalculationResult(message, LOAD_FLOW);
    }

    @Bean
    public Consumer<Message<String>> consumeLoadFlowRunning() {
        return message -> consumeCalculationRunning(message, LOAD_FLOW);
    }

    @Bean
    public Consumer<Message<String>> consumeLoadFlowStopped() {
        return message -> consumeCalculationStopped(message, LOAD_FLOW);
    }

    @Bean
    public Consumer<Message<String>> consumeLoadFlowFailed() {
        return message -> consumeCalculationFailed(message, LOAD_FLOW);
    }

    @Bean
    public Consumer<Message<String>> consumeShortCircuitAnalysisDebug() {
        return message -> {
            String busId = message.getHeaders().get(HEADER_BUS_ID, String.class);
            ComputationType computationType = !StringUtils.isEmpty(busId) ? SHORT_CIRCUIT_ONE_BUS : SHORT_CIRCUIT;
            consumeCalculationDebug(message, computationType);
        };
    }

    @Bean
    public Consumer<Message<String>> consumeShortCircuitAnalysisResult() {
        return message -> {
            String busId = message.getHeaders().get(HEADER_BUS_ID, String.class);
            if (!StringUtils.isEmpty(busId)) {
                consumeCalculationResult(message, SHORT_CIRCUIT_ONE_BUS);
            } else {
                consumeCalculationResult(message, SHORT_CIRCUIT);
            }
        };
    }

    @Bean
    public Consumer<Message<String>> consumeShortCircuitAnalysisRunning() {
        return message -> {
            String busId = message.getHeaders().get(HEADER_BUS_ID, String.class);
            if (!StringUtils.isEmpty(busId)) {
                consumeCalculationRunning(message, SHORT_CIRCUIT_ONE_BUS);
            } else {
                consumeCalculationRunning(message, SHORT_CIRCUIT);
            }
        };
    }

    @Bean
    public Consumer<Message<String>> consumeShortCircuitAnalysisStopped() {
        return message -> consumeCalculationStopped(message, SHORT_CIRCUIT);
    }

    @Bean
    public Consumer<Message<String>> consumeShortCircuitAnalysisFailed() {
        return message -> {
            String busId = message.getHeaders().get(HEADER_BUS_ID, String.class);
            if (!StringUtils.isEmpty(busId)) {
                consumeCalculationFailed(message, SHORT_CIRCUIT_ONE_BUS);
            } else {
                consumeCalculationFailed(message, SHORT_CIRCUIT);
            }
        };
    }

    @Bean
    public Consumer<Message<String>> consumeVoltageInitDebug() {
        return message -> consumeCalculationDebug(message, VOLTAGE_INITIALIZATION);
    }

    @Bean
    public Consumer<Message<String>> consumeVoltageInitRunning() {
        return message -> consumeCalculationRunning(message, VOLTAGE_INITIALIZATION);
    }

    @Bean
    public Consumer<Message<String>> consumeVoltageInitStopped() {
        return message -> consumeCalculationStopped(message, VOLTAGE_INITIALIZATION);
    }

    @Bean
    public Consumer<Message<String>> consumeVoltageInitFailed() {
        return message -> consumeCalculationFailed(message, VOLTAGE_INITIALIZATION);
    }

    @Bean
    public Consumer<Message<String>> consumeVoltageInitCancelFailed() {
        return message -> consumeCalculationCancelFailed(message, VOLTAGE_INITIALIZATION, NotificationService.UPDATE_TYPE_VOLTAGE_INIT_CANCEL_FAILED);
    }

    @Bean
    public Consumer<Message<String>> consumeStateEstimationResult() {
        return message -> consumeCalculationResult(message, STATE_ESTIMATION);
    }

    @Bean
    public Consumer<Message<String>> consumeStateEstimationRunning() {
        return message -> consumeCalculationRunning(message, STATE_ESTIMATION);
    }

    @Bean
    public Consumer<Message<String>> consumeStateEstimationDebug() {
        return message -> consumeCalculationDebug(message, STATE_ESTIMATION);
    }

    @Bean
    public Consumer<Message<String>> consumeStateEstimationStopped() {
        return message -> consumeCalculationStopped(message, STATE_ESTIMATION);
    }

    @Bean
    public Consumer<Message<String>> consumeStateEstimationFailed() {
        return message -> consumeCalculationFailed(message, STATE_ESTIMATION);
    }

    @Bean
    public Consumer<Message<String>> consumePccMinResult() {
        return message -> consumeCalculationResult(message, PCC_MIN);
    }

    @Bean
    public Consumer<Message<String>> consumePccMinRunning() {
        return message -> consumeCalculationRunning(message, PCC_MIN);
    }

    @Bean
    public Consumer<Message<String>> consumePccMinStopped() {
        return message -> consumeCalculationStopped(message, PCC_MIN);
    }

    @Bean
    public Consumer<Message<String>> consumePccMinFailed() {
        return message -> consumeCalculationFailed(message, PCC_MIN);
    }

    @Bean
    public Consumer<Message<String>> consumeAsymmetricalLoadResult() {
        return message -> consumeCalculationResult(message, ASYMMETRICAL_LOAD);
    }

    @Bean
    public Consumer<Message<String>> consumeAsymmetricalLoadRunning() {
        return message -> consumeCalculationRunning(message, ASYMMETRICAL_LOAD);
    }

    @Bean
    public Consumer<Message<String>> consumeAsymmetricalLoadStopped() {
        return message -> consumeCalculationStopped(message, ASYMMETRICAL_LOAD);
    }

    @Bean
    public Consumer<Message<String>> consumeAsymmetricalLoadFailed() {
        return message -> consumeCalculationFailed(message, ASYMMETRICAL_LOAD);
    }

    @Bean
    public Consumer<Message<String>> consumeLogicalControlsResult() {
        return message -> consumeCalculationResult(message, LOGICAL_CONTROLS);
    }

    @Bean
    public Consumer<Message<String>> consumeLogicalControlsRunning() {
        return message -> consumeCalculationRunning(message, LOGICAL_CONTROLS);
    }

    @Bean
    public Consumer<Message<String>> consumeLogicalControlsStopped() {
        return message -> consumeCalculationStopped(message, LOGICAL_CONTROLS);
    }

    @Bean
    public Consumer<Message<String>> consumeLogicalControlsFailed() {
        return message -> consumeCalculationFailed(message, LOGICAL_CONTROLS);
    }

    public void consumeNetworkExportFinished(Message<String> msg) {
        handleNetworkExportResult(msg, null);
    }

    public void consumeNetworkExportFailed(Message<String> msg) {
        // String longer than 1024 bytes are converted to com.rabbitmq.client.LongString (https://docs.spring.io/spring-amqp/docs/3.0.0/reference/html/#message-properties-converters)
        String errorMessage = Objects.toString(msg.getHeaders().get(StudyConstants.HEADER_ERROR_MESSAGE), NETWORK_EXPORT_FAILED_DEFAULT_MESSAGE);
        handleNetworkExportResult(msg, errorMessage);
    }

    private void handleNetworkExportResult(Message<String> msg, String exportErrorMessage) {
        String receiverString = msg.getHeaders().get(HEADER_RECEIVER, String.class);
        if (receiverString == null) {
            return;
        }

        String errorMessage = exportErrorMessage;
        NetworkExportReceiver receiver = null;
        UUID exportUuid = null;
        NodeExportInfos nodeExport = null;
        try {
            receiver = readUrlEncodedHeader(receiverString, NetworkExportReceiver.class);
            exportUuid = getExportUuid(msg);
            nodeExport = readUrlEncodedHeader(msg.getHeaders().get(HEADER_EXPORT_INFOS, String.class), NodeExportInfos.class);
            if (errorMessage == null && nodeExport != null && nodeExport.exportToGridExplore()) {
                //Create case in directory-server and case-server
                createCase(msg.getHeaders().get(HEADER_S3_KEY, String.class), nodeExport, receiver.getUserId(),
                    msg.getHeaders().get(HEADER_EXPORT_CONTENT_TYPE, String.class));
            }
        } catch (Exception e) {
            // keep the original export error if any, the exception is only a consequence of it
            errorMessage = Objects.requireNonNullElse(errorMessage, Objects.requireNonNullElse(e.getMessage(), NETWORK_EXPORT_FAILED_DEFAULT_MESSAGE));
            LOGGER.error(e.toString(), e);
        }
        notifyNetworkExportResult(receiver, exportUuid, nodeExport, errorMessage);
    }

    private <T> T readUrlEncodedHeader(String headerValue, Class<T> valueType) throws JsonProcessingException {
        return headerValue == null ? null : objectMapper.readValue(URLDecoder.decode(headerValue, StandardCharsets.UTF_8), valueType);
    }

    private static UUID getExportUuid(Message<String> msg) {
        String exportUuid = msg.getHeaders().get(HEADER_EXPORT_UUID, String.class);
        return exportUuid == null ? null : UUID.fromString(exportUuid);
    }

    private void notifyNetworkExportResult(NetworkExportReceiver receiver, UUID exportUuid, NodeExportInfos nodeExport, String errorMessage) {
        UUID studyUuid = receiver != null ? receiver.getStudyUuid() : null;
        String userId = receiver != null ? receiver.getUserId() : "";
        String fileName = nodeExport != null ? nodeExport.fileName() : "";
        boolean exportToGridExplore = nodeExport != null && nodeExport.exportToGridExplore();
        networkModificationTreeService.updateExportNetworkStatus(exportUuid, errorMessage == null ? ExportNetworkStatus.SUCCESS : ExportNetworkStatus.FAILED);
        notificationService.emitNetworkExportFinished(studyUuid, exportUuid, fileName, exportToGridExplore, userId, errorMessage);
    }

    public void createCase(String s3Key, NodeExportInfos nodeExport, String userId, String exportContentType) {
        UUID caseUuid = caseService.createCase(s3Key, exportContentType);
        directoryService.createElement(nodeExport.directoryUuid(), nodeExport.description(), caseUuid, nodeExport.fileName(), DirectoryService.CASE, userId, false);
    }

    @Bean
    public Consumer<Message<String>> consumeNetworkExportFinished() {
        return this::consumeNetworkExportFinished;
    }

    @Bean
    public Consumer<Message<String>> consumeNetworkExportFailed() {
        return this::consumeNetworkExportFailed;
    }

    @Bean
    public Consumer<Message<Map<ReferenceType, List<ReferenceAttributes>>>> consumeSharedElementUpdate() {
        return message -> {
            boolean onlyMetadata = false;
            if (message.getHeaders().containsKey(HEADER_ONLY_METADATA)) {
                onlyMetadata = message.getHeaders().get(HEADER_ONLY_METADATA, Boolean.class);
            }
            handleSharedElementUpdate(message.getPayload(), onlyMetadata);
        };
    }

    @Bean
    public Consumer<Message<List<ModificationReference>>> consumeCompositeLinksChanges() {
        return this::handleCompositeLinksChanges;
    }

    /**
     * Keeps the references registered on the shared elements in directory-server in sync with the modification-references
     * network-modification-server created, moved or deleted in the group of a node.
     */
    void handleCompositeLinksChanges(Message<List<ModificationReference>> message) {
        SharingLinkAction action = SharingLinkAction.valueOf(String.valueOf(message.getHeaders().get(HEADER_ACTION)));
        UUID groupUuid = UUID.fromString(String.valueOf(message.getHeaders().get(HEADER_GROUP_UUID)));
        String userId = message.getHeaders().get(HEADER_USER_ID, String.class);
        List<ModificationReference> references = message.getPayload();

        // DELETE does not need the node owning the group: it may already be gone, typically when the group
        // deletion was itself triggered by a node or a study deletion. Resolving it anyway would make the whole
        // handler fail before cleaning up the references, leaving them dangling in directory-server.
        if (action == SharingLinkAction.DELETE) {
            directoryService.removeSharingLinks(references, userId);
            return;
        }

        NodeInfos nodeInfos = networkModificationTreeService.findNodeInfosByModificationGroupUuid(groupUuid);
        switch (action) {
            case CREATE ->
                directoryService.createSharingLinks(references, nodeInfos.studyUuid(), nodeInfos.nodeUuid(), false, userId);
            case RECREATE ->
                directoryService.createSharingLinks(references, nodeInfos.studyUuid(), nodeInfos.nodeUuid(), true, userId);
            case UPDATE ->
                directoryService.updateSharingLinks(references, nodeInfos.studyUuid(), nodeInfos.nodeUuid(), userId);
            default -> throw new IllegalStateException("Unexpected action: " + action);
        }
    }

    private void handleSharedElementUpdate(Map<ReferenceAttributes.ReferenceType, List<ReferenceAttributes>> referencesByType, boolean onlyMetadata) {
        Map<UUID, List<UUID>> modificationUuidsByNodes = new HashMap<>();
        referencesByType.forEach((_, references) -> references.forEach(ref -> {
            UUID nodeId = ref.getReferenceNodeId();
            if (nodeId != null) {
                modificationUuidsByNodes.computeIfAbsent(nodeId, k -> new ArrayList<>()).add(ref.getReferenceId());
            }
        }));
        modificationUuidsByNodes.entrySet().forEach(entry -> {
                try {
                    handleSharedModificationsUpdate(entry.getKey(), entry.getValue(), onlyMetadata);
                } catch (Exception e) {
                    LOGGER.error(String.format("Could not handle shared modifications update for node %s", entry.getKey()), e);
                }
            }
        );
    }

    private void handleSharedModificationsUpdate(UUID nodeUuid, List<UUID> networkModificationUuids, boolean onlyMetada) {
        if (networkModificationUuids.isEmpty()) {
            return;
        }
        UUID studyUuid = networkModificationTreeService.getStudyUuidForNodeId(nodeUuid);
        if (!onlyMetada) {
            nodeActivityRunnerService.runBatchAction(BatchActionType.INVALIDATE_NODE_TREE, studyUuid, nodeUuid);
        }
        notificationService.emitSharedModificationsUpdated(studyUuid, nodeUuid, networkModificationUuids);
    }
}
