/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.service.securityanalysis;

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
import org.gridsuite.study.server.utils.annotations.MainService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.dto.ComputationType.SECURITY_ANALYSIS;

/**
 * @author Bassel El Cheikh <bassel.el-cheikh_externe at rte-france.com>
 */

@Service
@MainService
public class SecurityAnalysisService extends AbstractComputationService {

    private final ObjectMapper objectMapper;

    private final SecurityAnalysisRestService securityAnalysisRestService;

    public SecurityAnalysisService(StudyRepository studyRepository,
                                   ComputationParametersService computationParametersService,
                                   NotificationService notificationService,
                                   SecurityAnalysisRestService securityAnalysisRestService,
                                   NetworkModificationTreeService networkModificationTreeService,
                                   ObjectMapper objectMapper,
                                   RootNetworkService rootNetworkService,
                                   RootNetworkNodeInfoService rootNetworkNodeInfoService,
                                   UserAdminService userAdminService) {
        super(studyRepository, notificationService, networkModificationTreeService, rootNetworkNodeInfoService,
            rootNetworkService, computationParametersService, userAdminService);
        this.securityAnalysisRestService = securityAnalysisRestService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public String getSecurityAnalysisParametersValues(UUID studyUuid) {
        StudyEntity studyEntity = getStudy(studyUuid);
        return securityAnalysisRestService.getSecurityAnalysisParameters(securityAnalysisRestService.getSecurityAnalysisParametersUuidOrElseCreateDefaults(studyEntity));
    }

    @Transactional
    public UUID runSecurityAnalysis(@NonNull UUID studyUuid, @NonNull UUID nodeUuid, @NonNull UUID rootNetworkUuid, String userId, UUID quotaId) {
        StudyEntity study = getStudy(studyUuid);

        UUID result = handleSecurityAnalysisRequest(study, nodeUuid, rootNetworkUuid, userId);

        handleQuotaStart(result, quotaId);
        return result;
    }

    private UUID handleSecurityAnalysisRequest(StudyEntity study, UUID nodeUuid, UUID rootNetworkUuid, String userId) {
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuid, rootNetworkUuid);
        UUID saReportUuid = networkModificationTreeService.getComputationReports(nodeUuid, rootNetworkUuid).getOrDefault(SECURITY_ANALYSIS.name(), UUID.randomUUID());
        networkModificationTreeService.updateComputationReportUuid(nodeUuid, rootNetworkUuid, SECURITY_ANALYSIS, saReportUuid);
        String receiver;
        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NodeReceiver(nodeUuid, rootNetworkUuid)),
                    StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        UUID prevResultUuid = rootNetworkNodeInfoService.getComputationResultUuid(nodeUuid, rootNetworkUuid, SECURITY_ANALYSIS);
        if (prevResultUuid != null) {
            securityAnalysisRestService.deleteResults(List.of(prevResultUuid));
        }

        var runSecurityAnalysisParametersInfos = new RunSecurityAnalysisParametersInfos(study.getSecurityAnalysisParametersUuid(), study.getLoadFlowParametersUuid());
        UUID result = securityAnalysisRestService.runSecurityAnalysis(networkUuid, variantId, runSecurityAnalysisParametersInfos,
                new ReportInfos(saReportUuid, nodeUuid), receiver, userId);
        updateComputationResultUuid(nodeUuid, rootNetworkUuid, result, SECURITY_ANALYSIS);
        notificationService.emitStudyChanged(study.getId(), nodeUuid, rootNetworkUuid, NotificationService.UPDATE_TYPE_SECURITY_ANALYSIS_STATUS);
        notificationService.emitElementUpdated(study.getId(), userId);
        return result;
    }

    @Transactional
    public void setSecurityAnalysisParametersValues(UUID studyUuid, String parameters, String userId) {
        setComputationParameters(
                studyUuid,
                parameters,
                userId,
                StudyEntity::getSecurityAnalysisParametersUuid,
                StudyEntity::setSecurityAnalysisParametersUuid,
                securityAnalysisRestService::createSecurityAnalysisParameters,
                securityAnalysisRestService::updateSecurityAnalysisParameters,
                SECURITY_ANALYSIS,
                List.of(rootNetworkNodeInfoService::invalidateSecurityAnalysisStatusOnAllNodes),
                NotificationService.UPDATE_TYPE_SECURITY_ANALYSIS_STATUS
        );
    }

    @Transactional
    public boolean resetSecurityAnalysisParametersValues(UUID studyUuid, String userId) {
        return resetComputationParameters(
                studyUuid,
                userId,
                StudyEntity::getSecurityAnalysisParametersUuid,
                StudyEntity::setSecurityAnalysisParametersUuid,
                UserProfileInfos::getSecurityAnalysisParameterId,
                securityAnalysisRestService,
                securityAnalysisRestService::resetSecurityAnalysisParameters,
                securityAnalysisRestService::createDefaultParameters,
                SECURITY_ANALYSIS,
                List.of(rootNetworkNodeInfoService::invalidateSecurityAnalysisStatusOnAllNodes),
                NotificationService.UPDATE_TYPE_SECURITY_ANALYSIS_STATUS
        );
    }

    public String getProviders() {
        return securityAnalysisRestService.getProviders();
    }

    public String getSecurityAnalysisParameters(UUID parameterUuid) {
        return securityAnalysisRestService.getParameters(parameterUuid);
    }

    public String getDefaultLimitReductions() {
        return securityAnalysisRestService.getDefaultLimitReductions();
    }

    public void updateSecurityAnalysisParameters(UUID parameterUuid, String parameters) {
        securityAnalysisRestService.updateParameters(parameterUuid, parameters);
    }

}
