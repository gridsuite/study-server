/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.powsybl.iidm.network.ThreeSides;
import com.powsybl.loadflow.LoadFlowParameters;
import org.gridsuite.filter.utils.EquipmentType;
import org.gridsuite.study.server.dto.IdentifiableInfos;
import org.gridsuite.study.server.dto.InfoTypeParameters;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitRestService;
import org.gridsuite.study.server.utils.ElementType;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.gridsuite.study.server.StudyConstants.DELIMITER;
import static org.gridsuite.study.server.dto.ComputationType.SHORT_CIRCUIT;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;
import static org.gridsuite.study.server.service.StudyService.STUDY_NOT_FOUND;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
@MainService
public class StudyNetworkMapService {
    private final RootNetworkService rootNetworkService;
    private final NetworkModificationTreeService networkModificationTreeService;
    private final NetworkMapService networkMapService;
    private final NetworkMapNodeResolver networkMapNodeResolver;
    private final StudyRepository studyRepository;
    private final LoadFlowRestService loadFlowRestService;
    private final FilterService filterService;
    private final RootNetworkNodeInfoService rootNetworkNodeInfoService;
    private final ShortCircuitRestService shortCircuitRestService;
    private final ObjectMapper objectMapper;

    public StudyNetworkMapService(RootNetworkService rootNetworkService,
                                  NetworkModificationTreeService networkModificationTreeService,
                                  NetworkMapService networkMapService,
                                  NetworkMapNodeResolver networkMapNodeResolver,
                                  StudyRepository studyRepository,
                                  LoadFlowRestService loadFlowRestService,
                                  FilterService filterService,
                                  RootNetworkNodeInfoService rootNetworkNodeInfoService,
                                  ShortCircuitRestService shortCircuitRestService,
                                  ObjectMapper objectMapper) {
        this.rootNetworkService = rootNetworkService;
        this.networkModificationTreeService = networkModificationTreeService;
        this.networkMapService = networkMapService;
        this.networkMapNodeResolver = networkMapNodeResolver;
        this.studyRepository = studyRepository;
        this.loadFlowRestService = loadFlowRestService;
        this.filterService = filterService;
        this.rootNetworkNodeInfoService = rootNetworkNodeInfoService;
        this.shortCircuitRestService = shortCircuitRestService;
        this.objectMapper = objectMapper;
    }

    public String getHvdcLineShuntCompensators(UUID nodeUuid, UUID rootNetworkUuid, boolean inUpstreamBuiltParentNode, String hvdcId) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getHvdcLineShuntCompensators(networkUuid, variantId, hvdcId);
    }

    public String getNetworkElementsIds(UUID nodeUuid,
                                        UUID rootNetworkUuid,
                                        List<String> substationsIds,
                                        boolean inUpstreamBuiltParentNode,
                                        String equipmentType,
                                        List<Double> nominalVoltages) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getElementsIds(networkUuid, variantId, substationsIds, equipmentType, nominalVoltages);
    }

    public String getNetworkCountries(UUID nodeUuid, UUID rootNetworkUuid, boolean inUpstreamBuiltParentNode) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getCountries(networkUuid, variantId);
    }

    public String getNetworkNominalVoltages(UUID nodeUuid, UUID rootNetworkUuid, boolean inUpstreamBuiltParentNode) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getNominalVoltages(networkUuid, variantId);
    }

    public String getBranchOr3WTVoltageLevelId(UUID nodeUuid,
                                                UUID rootNetworkUuid,
                                                boolean inUpstreamBuiltParentNode,
                                                String equipmentId,
                                                ThreeSides side) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getBranchOr3WTVoltageLevelId(networkUuid, variantId, equipmentId, side);
    }

    public String getVoltageLevelEquipments(UUID nodeUuid, UUID rootNetworkUuid, boolean inUpstreamBuiltParentNode, String voltageLevelId) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        String equipmentPath = "voltage-levels" + DELIMITER + voltageLevelId + DELIMITER + "equipments";
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getEquipmentsMapData(networkUuid, variantId, null, equipmentPath);
    }

    @Transactional
    public String getAllMapData(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, List<String> substationsIds) {
        StudyEntity studyEntity = getStudy(studyUuid);
        LoadFlowParameters loadFlowParameters = getCommonParameters(studyEntity);
        Map<String, Map<String, String>> optionalParameters = new HashMap<>();
        Stream.of(
                String.valueOf(ElementType.BRANCH),
                String.valueOf(ElementType.LINE),
                String.valueOf(ElementType.TIE_LINE),
                String.valueOf(ElementType.TWO_WINDINGS_TRANSFORMER),
                String.valueOf(ElementType.BATTERY)
        ).forEach(type -> optionalParameters.put(
                type,
                new HashMap<>(Map.of(InfoTypeParameters.QUERY_PARAM_DC_POWERFACTOR, String.valueOf(loadFlowParameters.getDcPowerFactor())))
        ));
        optionalParameters.get(String.valueOf(ElementType.BRANCH)).put(
                InfoTypeParameters.QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS,
                String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBranchOperationalLimitGroup()));
        optionalParameters.get(String.valueOf(ElementType.BRANCH)).put(
                InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBranchBus()));
        optionalParameters.get(String.valueOf(ElementType.LINE)).put(
                InfoTypeParameters.QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS,
                String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadLineOperationalLimitGroup()));
        optionalParameters.get(String.valueOf(ElementType.LINE)).put(
                InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadLineBus()));
        optionalParameters.get(String.valueOf(ElementType.TWO_WINDINGS_TRANSFORMER)).put(
                InfoTypeParameters.QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS,
                String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadTwtOperationalLimitGroup()));
        optionalParameters.get(String.valueOf(ElementType.TWO_WINDINGS_TRANSFORMER)).put(
                InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadTwtBus()));
        optionalParameters.put(String.valueOf(ElementType.GENERATOR),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_REGULATING_TERMINALS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadGeneratorRegulatingTerminal()),
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadGeneratorBus())));
        optionalParameters.put(String.valueOf(ElementType.BATTERY),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_REGULATING_TERMINALS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBatteryRegulatingTerminal()),
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBatteryBus())));
        optionalParameters.put(String.valueOf(ElementType.LOAD),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadLoadBus())));
        optionalParameters.put(String.valueOf(ElementType.STATIC_VAR_COMPENSATOR),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadSvcBus())));
        optionalParameters.put(String.valueOf(ElementType.SHUNT_COMPENSATOR),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadShuntBus())));
        optionalParameters.put(String.valueOf(ElementType.BUSBAR_SECTION),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBusbarSectionBus())));
        optionalParameters.put(String.valueOf(ElementType.BUS),
                Map.of(
                        InfoTypeParameters.QUERY_PARAM_LOAD_NETWORK_COMPONENTS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBusNetworkComponents())));
        return networkMapService.getAllElementsInfos(
                rootNetworkService.getNetworkUuid(rootNetworkUuid),
                networkModificationTreeService.getVariantId(nodeUuid, rootNetworkUuid),
                substationsIds,
                optionalParameters);
    }

    public List<IdentifiableInfos> getVoltageLevelBusesOrBusbarSections(UUID nodeUuid, UUID rootNetworkUuid, String voltageLevelId, boolean inUpstreamBuiltParentNode) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getVoltageLevelBusesOrBusbarSections(networkUuid, variantId, voltageLevelId, "buses-or-busbar-sections");
    }

    public String getVoltageLevelTopologyInfos(UUID nodeUuid, UUID rootNetworkUuid, String voltageLevelId, boolean inUpstreamBuiltParentNode, String path) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getVoltageLevelTopologyInfos(networkUuid, variantId, voltageLevelId, path);
    }

    public String getVoltageLevelSubstationId(UUID nodeUuid, UUID rootNetworkUuid, String voltageLevelId, boolean inUpstreamBuiltParentNode) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        return networkMapService.getVoltageLevelSubstationId(networkUuid, variantId, voltageLevelId);
    }

    @Transactional
    public String getNetworkElementsInfosFromFilters(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, EquipmentType equipmentType, String infoType, List<UUID> filterUuids) {
        networkModificationTreeService.assertIsRootNetworkAndNodeInStudy(studyUuid, rootNetworkUuid, nodeUuid);
        // Get the requested info for the filtered equipment ids
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, true);
        StudyEntity studyEntity = getStudy(studyUuid);
        String variantId = networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid);
        UUID networkUuid = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        // Get the list of equipment ids that match the filter
        List<String> equipmentIds = filterService.evaluateFiltersToNetworkElementIds(networkUuid, filterUuids, variantId);
        LoadFlowParameters loadFlowParameters = getCommonParameters(studyEntity);

        return networkMapService.getElementsInfosByIds(
                networkUuid,
                variantId,
                String.valueOf(equipmentType),
                infoType,
                getOptionalParameters(String.valueOf(equipmentType), studyEntity, loadFlowParameters),
                equipmentIds
        );
    }

    @Transactional
    public String getNetworkElementInfos(UUID studyUuid,
                                         UUID nodeUuid,
                                         UUID rootNetworkUuid,
                                         String elementType,
                                         InfoTypeParameters infoTypeParameters,
                                         String elementId,
                                         boolean inUpstreamBuiltParentNode) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        StudyEntity studyEntity = getStudy(studyUuid);
        LoadFlowParameters loadFlowParameters = getCommonParameters(studyEntity);
        return networkMapService.getElementInfos(
                rootNetworkService.getNetworkUuid(rootNetworkUuid),
                networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid),
                elementType,
                infoTypeParameters.getInfoType(),
                getSingleElementOptionalParameters(elementId, elementType, studyEntity, nodeUuid, rootNetworkUuid, loadFlowParameters),
                elementId);
    }

    @Transactional
    public String getNetworkElementsInfos(UUID studyUuid,
                                          UUID nodeUuid,
                                          UUID rootNetworkUuid,
                                          List<String> substationsIds,
                                          String infoType,
                                          String elementType,
                                          boolean inUpstreamBuiltParentNode,
                                          List<Double> nominalVoltages) {
        UUID nodeUuidToSearchIn = networkMapNodeResolver.getNodeUuidToSearchIn(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode);
        StudyEntity studyEntity = getStudy(studyUuid);
        LoadFlowParameters loadFlowParameters = getCommonParameters(studyEntity);
        return networkMapService.getElementsInfos(
                rootNetworkService.getNetworkUuid(rootNetworkUuid),
                networkModificationTreeService.getVariantId(nodeUuidToSearchIn, rootNetworkUuid),
                substationsIds,
                elementType,
                nominalVoltages,
                infoType,
                getOptionalParameters(elementType, studyEntity, loadFlowParameters));
    }

    private StudyEntity getStudy(UUID studyUuid) {
        return studyRepository.findById(studyUuid).orElseThrow(() -> new StudyException(NOT_FOUND, STUDY_NOT_FOUND));
    }

    private LoadFlowParameters getCommonParameters(StudyEntity studyEntity) {
        UUID loadFlowParamsUuid = loadFlowRestService.getLoadFlowParametersOrDefaultsUuid(studyEntity);
        return loadFlowRestService.getCommonParameters(loadFlowParamsUuid);
    }

    private static Map<String, String> getOptionalParameters(String elementType, StudyEntity studyEntity, LoadFlowParameters loadFlowParameters) {
        Map<String, String> additionalParameters = new HashMap<>();
        additionalParameters.put(InfoTypeParameters.QUERY_PARAM_DC_POWERFACTOR, String.valueOf(loadFlowParameters.getDcPowerFactor()));
        switch (elementType.toLowerCase()) {
            case "branch" -> {
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBranchOperationalLimitGroup()));
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBranchBus()));
            }
            case "line" -> {
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadLineOperationalLimitGroup()));
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadLineBus()));
            }
            case "two_windings_transformer" -> {
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadTwtOperationalLimitGroup()));
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadTwtBus()));
            }
            case "generator" -> {
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_REGULATING_TERMINALS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadGeneratorRegulatingTerminal()));
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadGeneratorBus()));
            }
            case "battery" -> {
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_REGULATING_TERMINALS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBatteryRegulatingTerminal()));
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                        String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBatteryBus()));
            }
            case "load" -> additionalParameters.put(
                    InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                    String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadLoadBus()));
            case "static_var_compensator" -> additionalParameters.put(
                    InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                    String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadSvcBus()));
            case "shunt_compensator" -> additionalParameters.put(
                    InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                    String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadShuntBus()));
            case "busbar_section" -> additionalParameters.put(
                    InfoTypeParameters.QUERY_PARAM_LOAD_BUS,
                    String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBusbarSectionBus()));
            case "bus" -> additionalParameters.put(
                    InfoTypeParameters.QUERY_PARAM_LOAD_NETWORK_COMPONENTS,
                    String.valueOf(studyEntity.getSpreadsheetParameters().isSpreadsheetLoadBusNetworkComponents()));
            default -> {
                // no specific parameter for the other element types
            }
        }
        return additionalParameters;
    }

    private Map<String, String> getSingleElementOptionalParameters(String elementId, String elementType, StudyEntity studyEntity, UUID nodeUuid, UUID rootNetworkUuid,
                                                                   LoadFlowParameters loadFlowParameters) {
        Map<String, String> additionalParameters = getOptionalParameters(elementType, studyEntity, loadFlowParameters);

        if ("voltage_level".equalsIgnoreCase(elementType)) {
            try {
                additionalParameters.put(
                        InfoTypeParameters.QUERY_PARAM_BUS_ID_TO_ICC_VALUES,
                        UriUtils.encode(objectMapper.writeValueAsString(getBusIdToIccValuesMap(elementId, nodeUuid, rootNetworkUuid)), StandardCharsets.UTF_8)
                );
            } catch (JsonProcessingException e) {
                throw new UncheckedIOException(e);
            }
        }

        return additionalParameters;
    }

    private Map<String, Double> getBusIdToIccValuesMap(String voltageLevelId, UUID nodeUuid, UUID rootNetworkUuid) {
        UUID shortCircuitResultUuid = rootNetworkNodeInfoService.getComputationResultUuid(nodeUuid, rootNetworkUuid, SHORT_CIRCUIT);
        return shortCircuitResultUuid != null ?
                shortCircuitRestService.getVoltageLevelIccValues(shortCircuitResultUuid, voltageLevelId) : Map.of();
    }
}
