/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.pccmin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.NonNull;
import org.gridsuite.study.server.dto.*;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.gridsuite.study.server.service.UserAdminService;
import org.gridsuite.study.server.service.common.AbstractComputationService;
import org.gridsuite.study.server.service.common.ComputationParametersService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.dto.ComputationType.PCC_MIN;

/**
 * @author Bassel El Cheikh <bassel.el-cheikh_externe at rte-france.com>
 */

@Service
@MainService
public class PccMinService extends AbstractComputationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(PccMinService.class);

    private final ObjectMapper objectMapper;
    private final PccMinRestService pccMinRestService;

    protected PccMinService(StudyRepository studyRepository,
                            ComputationParametersService computationParametersService,
                            NotificationService notificationService,
                            RootNetworkNodeInfoService rootNetworkNodeInfoService,
                            PccMinRestService pccMinRestService,
                            NetworkModificationTreeService networkModificationTreeService,
                            UserAdminService userAdminService,
                            ObjectMapper objectMapper,
                            RootNetworkService rootNetworkService) {
        super(studyRepository, notificationService, networkModificationTreeService, rootNetworkNodeInfoService,
            rootNetworkService, computationParametersService, userAdminService);
        this.pccMinRestService = pccMinRestService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public String getPccMinParameters(UUID studyUuid) {
        StudyEntity studyEntity = getStudy(studyUuid);
        return pccMinRestService.getPccMinParameters(pccMinRestService.getPccMinParametersUuidOrElseCreateDefaults(studyEntity));
    }

    @Transactional
    public UUID runPccMin(@NonNull UUID studyUuid, @NonNull UUID nodeUuid, @NonNull UUID rootNetworkUuid, String userId, UUID quotaId) {
        StudyEntity studyEntity = getStudy(studyUuid);

        UUID result = handlePccMinRequest(studyEntity, nodeUuid, rootNetworkUuid, userId);

        handleQuotaStart(result, quotaId);
        return result;
    }

    private UUID handlePccMinRequest(StudyEntity studyEntity, UUID nodeUuid, UUID rootNetworkUuid, String userId) {
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuid, rootNetworkUuid);
        UUID reportUuid = networkModificationTreeService.getComputationReports(nodeUuid, rootNetworkUuid).getOrDefault(PCC_MIN.name(), UUID.randomUUID());
        networkModificationTreeService.updateComputationReportUuid(nodeUuid, rootNetworkUuid, PCC_MIN, reportUuid);
        String receiver;
        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NodeReceiver(nodeUuid, rootNetworkUuid)), StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        UUID prevResultUuid = rootNetworkNodeInfoService.getComputationResultUuid(nodeUuid, rootNetworkUuid, PCC_MIN);
        if (prevResultUuid != null) {
            pccMinRestService.deleteResults(List.of(prevResultUuid));
        }
        var runPccMinParametersInfos = new RunPccMinParametersInfos(studyEntity.getShortCircuitParametersUuid(), studyEntity.getPccMinParametersUuid(), null);

        UUID result = pccMinRestService.runPccMin(networkUuid, variantId, runPccMinParametersInfos, new ReportInfos(reportUuid, nodeUuid), receiver, userId);
        updateComputationResultUuid(nodeUuid, rootNetworkUuid, result, PCC_MIN);
        notificationService.emitStudyChanged(studyEntity.getId(), nodeUuid, rootNetworkUuid, NotificationService.UPDATE_TYPE_PCC_MIN_STATUS);
        notificationService.emitElementUpdated(studyEntity.getId(), userId);
        return result;
    }

    @Transactional
    public void setPccMinParameters(UUID studyUuid, String parameters, String userId) {
        createOrUpdatePccMinParameters(getStudy(studyUuid), parameters);
        invalidateAndNotifyParametersChanged(studyUuid, userId);
    }

    @Transactional
    public boolean resetPccMinParameters(UUID studyUuid, String userId) {
        boolean userProfileIssue = resetParameters(getStudy(studyUuid), userId);
        invalidateAndNotifyParametersChanged(studyUuid, userId);
        return userProfileIssue;
    }

    private void invalidateAndNotifyParametersChanged(UUID studyUuid, String userId) {
        rootNetworkNodeInfoService.invalidatePccMinStatusOnAllNodes(studyUuid);
        notificationService.emitStudyChanged(studyUuid, null, null, NotificationService.UPDATE_TYPE_PCC_MIN_STATUS);
        notificationService.emitElementUpdated(studyUuid, userId);
        notificationService.emitComputationParamsChanged(studyUuid, PCC_MIN);
    }

    public boolean resetParameters(StudyEntity studyEntity, String userId) {
        UUID existingPccMinParametersUuid = studyEntity.getPccMinParametersUuid();
        boolean userProfileIssue = false;

        UserProfileInfos userProfileInfos = userAdminService.getUserProfile(userId);
        if (userProfileInfos.getPccMinParameterId() != null) {
            // reset case, with existing profile, having default pcc min params
            try {
                UUID pccMinParametersFromProfileUuid = pccMinRestService.duplicateParameters(userProfileInfos.getPccMinParameterId());
                studyEntity.setPccMinParametersUuid(pccMinParametersFromProfileUuid);
                pccMinRestService.doDeleteComputationParameters(existingPccMinParametersUuid, PCC_MIN.getLabel(), LOGGER);
                return userProfileIssue;
            } catch (Exception e) {
                userProfileIssue = true;
                LOGGER.error(String.format("Could not duplicate pcc min parameters with id '%s' from user/profile '%s/%s'. Using default parameters",
                        userProfileInfos.getPccMinParameterId(), userId, userProfileInfos.getName()), e);
                // in case of duplication error (ex: wrong/dangling uuid in the profile), move on with default params below
            }
        }
        // no params in profile, or duplication failed: fall back to default params
        resetPccMinParameters(studyEntity);
        return userProfileIssue;
    }

    public void createOrUpdatePccMinParameters(StudyEntity studyEntity, String parameters) {
        UUID existingPccMinParametersUuid = studyEntity.getPccMinParametersUuid();

        if (existingPccMinParametersUuid == null) {
            existingPccMinParametersUuid = pccMinRestService.createPccMinParameters(parameters);
            studyEntity.setPccMinParametersUuid(existingPccMinParametersUuid);
        } else {
            pccMinRestService.updatePccMinParameters(existingPccMinParametersUuid, parameters);
        }
    }

    public void resetPccMinParameters(StudyEntity studyEntity) {
        UUID existingPccMinParametersUuid = studyEntity.getPccMinParametersUuid();

        if (existingPccMinParametersUuid != null) {
            pccMinRestService.resetPccMinParameters(existingPccMinParametersUuid);
        }
    }

    public String getPccMinParametersByUuid(UUID parameterUuid) {
        return pccMinRestService.getParameters(parameterUuid);
    }
}
