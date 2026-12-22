/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.study.server.dto.ComputationType;
import org.gridsuite.study.server.dto.ServiceStatusInfos;
import org.gridsuite.study.server.dto.ServiceStatusInfos.ServiceStatus;
import org.gridsuite.study.server.dto.UserProfileInfos;
import org.gridsuite.study.server.dto.computation.ComputationParameterUUIDs;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.service.*;
import org.gridsuite.study.server.service.client.RemoteServiceName;
import org.gridsuite.study.server.service.dynamicmargincalculation.DynamicMarginCalculationRestService;
import org.gridsuite.study.server.service.dynamicsecurityanalysis.DynamicSecurityAnalysisRestService;
import org.gridsuite.study.server.service.dynamicsimulation.DynamicSimulationRestService;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.pccmin.PccMinRestService;
import org.gridsuite.study.server.service.securityanalysis.SecurityAnalysisRestService;
import org.gridsuite.study.server.service.sensitivityanalysis.SensitivityAnalysisRestService;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitRestService;
import org.gridsuite.study.server.service.stateestimation.StateEstimationRestService;
import org.gridsuite.study.server.service.voltageinit.VoltageInitRestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * @author Abdelsalem HEDHILI <abdelsalem.hedhili at rte-france.com>
 */

@Service
public class ComputationParametersService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ComputationParametersService.class);

    private final UserAdminService userAdminService;
    private final RemoteServicesInspector remoteServicesInspector;
    private final ObjectMapper objectMapper;
    private final List<ComputationParametersDefinition> computationParametersDefinitions;

    // this is useful to avoid repetitive calls when doing operation on all computation types (duplicate, delete, export)
    private record ComputationParametersDefinition(
            ComputationType type,
            RemoteServiceName serviceName,
            Function<StudyEntity, UUID> studyParameterGetter,
            Function<UserProfileInfos, UUID> profileParameterGetter,
            ComputationParameters service,
            BiConsumer<ComputationParameterUUIDs.ComputationParameterUUIDsBuilder, UUID> parametersSetter,
            // null for the computations whose parameters are not exported
            Function<UUID, ?> parametersFetcher
    ) {
    }

    public ComputationParametersService(SecurityAnalysisRestService securityAnalysisService,
                                        SensitivityAnalysisRestService sensitivityAnalysisService,
                                        LoadFlowRestService loadFlowRestService,
                                        ShortCircuitRestService shortCircuitService,
                                        VoltageInitRestService voltageInitService,
                                        DynamicSimulationRestService dynamicSimulationRestService,
                                        DynamicSecurityAnalysisRestService dynamicSecurityAnalysisRestService,
                                        DynamicMarginCalculationRestService dynamicMarginCalculationRestService,
                                        StateEstimationRestService stateEstimationService,
                                        PccMinRestService pccMinService,
                                        UserAdminService userAdminService,
                                        RemoteServicesInspector remoteServicesInspector,
                                        ObjectMapper objectMapper) {

        this.userAdminService = userAdminService;
        this.remoteServicesInspector = remoteServicesInspector;
        this.objectMapper = objectMapper;
        this.computationParametersDefinitions = List.of(
                new ComputationParametersDefinition(
                        ComputationType.LOAD_FLOW,
                        RemoteServiceName.LOADFLOW_SERVER,
                        StudyEntity::getLoadFlowParametersUuid,
                        UserProfileInfos::getLoadFlowParameterId,
                    loadFlowRestService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::loadFlowParametersUuid,
                        loadFlowRestService::getParameters),
                new ComputationParametersDefinition(
                        ComputationType.SHORT_CIRCUIT,
                        RemoteServiceName.SHORTCIRCUIT_SERVER,
                        StudyEntity::getShortCircuitParametersUuid,
                        UserProfileInfos::getShortcircuitParameterId,
                        shortCircuitService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::shortCircuitParametersUuid,
                        shortCircuitService::getParameters),
                new ComputationParametersDefinition(
                        ComputationType.DYNAMIC_SIMULATION,
                        RemoteServiceName.DYNAMIC_SIMULATION_SERVER,
                        StudyEntity::getDynamicSimulationParametersUuid,
                        UserProfileInfos::getDynamicSimulationParameterId,
                        dynamicSimulationRestService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::dynamicSimulationParametersUuid,
                        null),
                new ComputationParametersDefinition(
                        ComputationType.VOLTAGE_INITIALIZATION,
                        RemoteServiceName.VOLTAGE_INIT_SERVER,
                        StudyEntity::getVoltageInitParametersUuid,
                        UserProfileInfos::getVoltageInitParameterId,
                        voltageInitService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::voltageInitParametersUuid,
                        voltageInitService::getParameters),
                new ComputationParametersDefinition(
                        ComputationType.SECURITY_ANALYSIS,
                        RemoteServiceName.SECURITY_ANALYSIS_SERVER,
                        StudyEntity::getSecurityAnalysisParametersUuid,
                        UserProfileInfos::getSecurityAnalysisParameterId,
                        securityAnalysisService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::securityAnalysisParametersUuid,
                        securityAnalysisService::getParameters),
                new ComputationParametersDefinition(
                        ComputationType.SENSITIVITY_ANALYSIS,
                        RemoteServiceName.SENSITIVITY_ANALYSIS_SERVER,
                        StudyEntity::getSensitivityAnalysisParametersUuid,
                        UserProfileInfos::getSensitivityAnalysisParameterId,
                        sensitivityAnalysisService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::sensitivityAnalysisParametersUuid,
                        sensitivityAnalysisService::getParameters),
                new ComputationParametersDefinition(
                        ComputationType.DYNAMIC_SECURITY_ANALYSIS,
                        RemoteServiceName.DYNAMIC_SECURITY_ANALYSIS_SERVER,
                        StudyEntity::getDynamicSecurityAnalysisParametersUuid,
                        UserProfileInfos::getDynamicSecurityAnalysisParameterId,
                        dynamicSecurityAnalysisRestService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::dynamicSecurityAnalysisParametersUuid,
                        null),
                new ComputationParametersDefinition(
                        ComputationType.DYNAMIC_MARGIN_CALCULATION,
                        RemoteServiceName.DYNAMIC_MARGIN_CALCULATION_SERVER,
                        StudyEntity::getDynamicMarginCalculationParametersUuid,
                        UserProfileInfos::getDynamicMarginCalculationParameterId,
                        dynamicMarginCalculationRestService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::dynamicMarginCalculationParametersUuid,
                        null),
                new ComputationParametersDefinition(
                        ComputationType.STATE_ESTIMATION,
                        RemoteServiceName.STATE_ESTIMATION_SERVER,
                        StudyEntity::getStateEstimationParametersUuid,
                        userProfileInfos -> null,
                        stateEstimationService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::stateEstimationParametersUuid,
                        null),
                new ComputationParametersDefinition(
                        ComputationType.PCC_MIN,
                        RemoteServiceName.PCC_MIN_SERVER,
                        StudyEntity::getPccMinParametersUuid,
                        UserProfileInfos::getPccMinParameterId,
                        pccMinService,
                        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder::pccMinParametersUuid,
                        pccMinService::getParameters)
        );
    }

    public ComputationParameterUUIDs createDefaultComputationParameters(String userId, UserProfileInfos userProfileInfos,
                                                                        UUID loadFlowParametersUuid) {
        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder parametersBuilder = ComputationParameterUUIDs.builder();
        computationParametersDefinitions.forEach(definition -> {
            if (definition.type() == ComputationType.LOAD_FLOW && loadFlowParametersUuid != null) {
                UUID duplicatedParametersUuid = definition.service().duplicateParameters(loadFlowParametersUuid);
                if (duplicatedParametersUuid == null) {
                    throw new IllegalStateException("Duplicated load flow parameters UUID must not be null");
                }
                definition.parametersSetter().accept(parametersBuilder, duplicatedParametersUuid);
            } else {
                definition.parametersSetter().accept(parametersBuilder, definition.service.doCreateDefaultParameters(
                        userId,
                        userProfileInfos,
                        definition.profileParameterGetter,
                        definition.type().getLabel(),
                        LOGGER
                    ));
            }
        });
        return parametersBuilder.build();
    }

    public ComputationParameterUUIDs duplicateParameters(StudyEntity sourceStudyEntity) {
        ComputationParameterUUIDs.ComputationParameterUUIDsBuilder parametersBuilder = ComputationParameterUUIDs.builder();
        computationParametersDefinitions.forEach(definition -> {
            UUID sourceParametersUuid = definition.studyParameterGetter().apply(sourceStudyEntity);
            if (sourceParametersUuid != null) {
                definition.parametersSetter().accept(parametersBuilder, definition.service().duplicateParameters(sourceParametersUuid));
            }
        });
        return parametersBuilder.build();
    }

    public void deleteComputationsParameters(StudyEntity studyEntity) {
        computationParametersDefinitions.forEach(definition ->
            definition.service().doDeleteComputationParameters(definition.studyParameterGetter().apply(studyEntity), definition.type().getLabel(), LOGGER)
        );
    }

    public boolean resetParameters(
            StudyEntity studyEntity,
            String userId,
            Function<StudyEntity, UUID> studyParameterGetter,
            BiConsumer<StudyEntity, UUID> studyParameterSetter,
            Function<UserProfileInfos, UUID> profileParameterGetter,
            ComputationParameters computationParameters,
            Consumer<UUID> resetParameters,
            Supplier<UUID> createDefaultParameters,
            String computationType
    ) {
        boolean userProfileIssue = false;
        UUID existingParametersUuid = studyParameterGetter.apply(studyEntity);

        UserProfileInfos userProfileInfos = userAdminService.getUserProfile(userId);
        UUID profileParameterId = userProfileInfos == null ? null : profileParameterGetter.apply(userProfileInfos);

        if (profileParameterId != null) {
            try {
                UUID parametersFromProfileUuid = computationParameters.duplicateParameters(profileParameterId);
                studyParameterSetter.accept(studyEntity, parametersFromProfileUuid);
                computationParameters.doDeleteComputationParameters(existingParametersUuid, computationType, LOGGER);
                return false;
            } catch (Exception e) {
                userProfileIssue = true;
                LOGGER.error(
                        "Could not duplicate {} parameters with id '{}' from user/profile '{}/{}'. Using default parameters",
                        computationType,
                        profileParameterId,
                        userId,
                        userProfileInfos.getName(),
                        e
                );
            }
        }

        resetParameters(studyEntity, studyParameterGetter, studyParameterSetter, resetParameters, createDefaultParameters);
        return userProfileIssue;
    }

    public <T> void createOrUpdateParameters(
            StudyEntity studyEntity,
            T parameters,
            Function<StudyEntity, UUID> studyParameterGetter,
            BiConsumer<StudyEntity, UUID> studyParameterSetter,
            Function<T, UUID> createParameters,
            BiConsumer<UUID, T> updateParameters
    ) {
        UUID existingParametersUuid = studyParameterGetter.apply(studyEntity);
        if (existingParametersUuid == null) {
            UUID newParametersUuid = createParameters.apply(parameters);
            studyParameterSetter.accept(studyEntity, newParametersUuid);
        } else {
            updateParameters.accept(existingParametersUuid, parameters);
        }
    }

    public void resetParameters(
            StudyEntity studyEntity,
            Function<StudyEntity, UUID> studyParameterGetter,
            BiConsumer<StudyEntity, UUID> studyParameterSetter,
            Consumer<UUID> resetParameters,
            Supplier<UUID> createDefaultParameters) {
        UUID existingParametersUuid = studyParameterGetter.apply(studyEntity);
        if (existingParametersUuid == null) {
            UUID newParametersUuid = createDefaultParameters.get();
            studyParameterSetter.accept(studyEntity, newParametersUuid);
        } else {
            resetParameters.accept(existingParametersUuid);
        }
    }

    public Map<ComputationType, String> exportParameters(StudyEntity studyEntity) throws JsonProcessingException {
        Map<ComputationType, String> parametersByType = new EnumMap<>(ComputationType.class);
        Set<String> downServices = remoteServicesInspector.getOptionalServices().stream()
                .filter(serviceStatus -> serviceStatus.status() == ServiceStatus.DOWN)
                .map(ServiceStatusInfos::name)
                .collect(Collectors.toSet());
        for (ComputationParametersDefinition definition : computationParametersDefinitions) {
            if (definition.parametersFetcher() == null || downServices.contains(definition.serviceName().serviceName())) {
                continue;
            }
            UUID parametersUuid = definition.studyParameterGetter().apply(studyEntity);
            if (parametersUuid != null) {
                Object parameters = definition.parametersFetcher().apply(parametersUuid);
                parametersByType.put(definition.type(), parameters instanceof String parametersJson ? parametersJson : objectMapper.writeValueAsString(parameters));
            }
        }
        return parametersByType;
    }
}
