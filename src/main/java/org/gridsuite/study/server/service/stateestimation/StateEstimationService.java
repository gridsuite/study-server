/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.stateestimation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.NonNull;
import org.gridsuite.study.server.dto.*;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.*;
import org.gridsuite.study.server.service.common.AbstractComputationService;
import org.gridsuite.study.server.service.common.ComputationParametersService;
import org.gridsuite.study.server.service.logicalcontrols.LogicalControlsRestService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.dto.ComputationType.LOGICAL_CONTROLS;
import static org.gridsuite.study.server.dto.ComputationType.STATE_ESTIMATION;

/**
 * @author Bassel El Cheikh <bassel.el-cheikh_externe at rte-france.com>
 */

@Service
@MainService
public class StateEstimationService extends AbstractComputationService {
    private final StateEstimationRestService stateEstimationRestService;
    private final LogicalControlsRestService logicalControlsRestService;
    private final ObjectMapper objectMapper;

    protected StateEstimationService(StudyRepository studyRepository,
                                     ComputationParametersService computationParametersService,
                                     NotificationService notificationService,
                                     RootNetworkNodeInfoService rootNetworkNodeInfoService, NetworkModificationTreeService networkModificationTreeService,
                                     RootNetworkService rootNetworkService,
                                     StateEstimationRestService stateEstimationRestService,
                                     LogicalControlsRestService logicalControlsRestService,
                                     UserAdminService userAdminService,
                                     ObjectMapper objectMapper) {
        super(studyRepository, notificationService, networkModificationTreeService, rootNetworkNodeInfoService, rootNetworkService, computationParametersService, userAdminService);
        this.stateEstimationRestService = stateEstimationRestService;
        this.logicalControlsRestService = logicalControlsRestService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public UUID runStateEstimation(@NonNull UUID studyUuid, @NonNull UUID nodeUuid, @NonNull UUID rootNetworkUuid, String userId, boolean debug, UUID quotaId) {
        StudyEntity studyEntity = getStudy(studyUuid);

        UUID result = handleStateEstimationRequest(studyEntity, nodeUuid, rootNetworkUuid, userId, debug);

        handleQuotaStart(result, quotaId);
        return result;
    }

    private UUID handleStateEstimationRequest(StudyEntity studyEntity, UUID nodeUuid, UUID rootNetworkUuid, String userId, boolean debug) {
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuid, rootNetworkUuid);
        UUID reportUuid = networkModificationTreeService.getComputationReports(nodeUuid, rootNetworkUuid).getOrDefault(STATE_ESTIMATION.name(), UUID.randomUUID());
        networkModificationTreeService.updateComputationReportUuid(nodeUuid, rootNetworkUuid, STATE_ESTIMATION, reportUuid);
        String receiver;
        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NodeReceiver(nodeUuid, rootNetworkUuid)), StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        UUID prevResultUuid = rootNetworkNodeInfoService.getComputationResultUuid(nodeUuid, rootNetworkUuid, STATE_ESTIMATION);
        if (prevResultUuid != null) {
            stateEstimationRestService.deleteResults(List.of(prevResultUuid));
        }

        UUID result = stateEstimationRestService.runStateEstimation(networkUuid, variantId, studyEntity.getStateEstimationParametersUuid(),
                new ReportInfos(reportUuid, nodeUuid), receiver, userId, debug);
        updateComputationResultUuid(nodeUuid, rootNetworkUuid, result, STATE_ESTIMATION);
        notificationService.emitStudyChanged(studyEntity.getId(), nodeUuid, rootNetworkUuid, NotificationService.UPDATE_TYPE_STATE_ESTIMATION_STATUS);
        notificationService.emitElementUpdated(studyEntity.getId(), userId);

        return result;
    }

    @Transactional
    public String getStateEstimationParameters(UUID studyUuid) {
        StudyEntity studyEntity = getStudy(studyUuid);
        return stateEstimationRestService.getStateEstimationParameters(stateEstimationRestService.getStateEstimationParametersUuidOrElseCreateDefaults(studyEntity));
    }

    @Transactional
    public void setStateEstimationParametersValues(UUID studyUuid, String parameters, String userId) {
        // note: changing state-estimation parameters invalidates both state estimation and logical controls results
        // (Logical controls use quality thresholds from state-estimation parameters)
        setComputationParameters(
                studyUuid,
                parameters,
                userId,
                StudyEntity::getStateEstimationParametersUuid,
                StudyEntity::setStateEstimationParametersUuid,
                stateEstimationRestService::createStateEstimationParameters,
                stateEstimationRestService::updateStateEstimationParameters,
                STATE_ESTIMATION,
                List.of(this::invalidateStateEstimationStatusOnAllNodes, this::invalidateLogicalControlsStatusOnAllNodes),
                NotificationService.UPDATE_TYPE_STATE_ESTIMATION_STATUS,
                NotificationService.UPDATE_TYPE_LOGICAL_CONTROLS_STATUS
        );
    }

    /** no state estimation parameters in user profile: always reset to default parameters */
    @Transactional
    public void resetStateEstimationParametersValues(UUID studyUuid, String userId) {
        StudyEntity studyEntity = getStudy(studyUuid);
        computationParametersService.resetParameters(
                studyEntity,
                StudyEntity::getStateEstimationParametersUuid,
                StudyEntity::setStateEstimationParametersUuid,
                stateEstimationRestService::resetStateEstimationParameters,
                stateEstimationRestService::createDefaultParameters
        );
        emitComputationParametersChanged(
                studyUuid,
                userId,
                STATE_ESTIMATION,
                List.of(this::invalidateStateEstimationStatusOnAllNodes, this::invalidateLogicalControlsStatusOnAllNodes),
                NotificationService.UPDATE_TYPE_STATE_ESTIMATION_STATUS,
                NotificationService.UPDATE_TYPE_LOGICAL_CONTROLS_STATUS
        );
    }

    private void invalidateStateEstimationStatusOnAllNodes(UUID studyUuid) {
        stateEstimationRestService.invalidateStateEstimationStatus(rootNetworkNodeInfoService.getComputationResultUuids(studyUuid, STATE_ESTIMATION));
    }

    private void invalidateLogicalControlsStatusOnAllNodes(UUID studyUuid) {
        logicalControlsRestService.invalidateLogicalControlsStatus(rootNetworkNodeInfoService.getComputationResultUuids(studyUuid, LOGICAL_CONTROLS));
    }

    public ResponseEntity<Resource> downloadDebugFile(UUID resultUuid) {
        return stateEstimationRestService.downloadDebugFile(resultUuid);
    }

    public String getStateEstimationMeasurements(@NonNull UUID nodeUuid, @NonNull UUID rootNetworkUuid, String globalFilters) {
        UUID resultUuid = rootNetworkNodeInfoService.getComputationResultUuid(nodeUuid, rootNetworkUuid, STATE_ESTIMATION);
        if (resultUuid == null) {
            return null;
        }
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuid, rootNetworkUuid);
        return stateEstimationRestService.getStateEstimationMeasurements(resultUuid, networkUuid, variantId, globalFilters);
    }
}
