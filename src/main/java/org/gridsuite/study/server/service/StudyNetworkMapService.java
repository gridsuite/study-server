/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.powsybl.iidm.network.ThreeSides;
import com.powsybl.loadflow.LoadFlowParameters;
import org.gridsuite.study.server.dto.InfoTypeParameters;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.utils.ElementType;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.gridsuite.study.server.StudyConstants.DELIMITER;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;
import static org.gridsuite.study.server.service.StudyService.STUDY_NOT_FOUND;

@Service
@MainService
public class StudyNetworkMapService {
    private final RootNetworkService rootNetworkService;
    private final NetworkModificationTreeService networkModificationTreeService;
    private final NetworkMapService networkMapService;
    private final NetworkMapNodeResolver networkMapNodeResolver;
    private final StudyRepository studyRepository;
    private final LoadFlowRestService loadFlowRestService;

    public StudyNetworkMapService(RootNetworkService rootNetworkService,
                                  NetworkModificationTreeService networkModificationTreeService,
                                  NetworkMapService networkMapService,
                                  NetworkMapNodeResolver networkMapNodeResolver,
                                  StudyRepository studyRepository,
                                  LoadFlowRestService loadFlowRestService) {
        this.rootNetworkService = rootNetworkService;
        this.networkModificationTreeService = networkModificationTreeService;
        this.networkMapService = networkMapService;
        this.networkMapNodeResolver = networkMapNodeResolver;
        this.studyRepository = studyRepository;
        this.loadFlowRestService = loadFlowRestService;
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

    private StudyEntity getStudy(UUID studyUuid) {
        return studyRepository.findById(studyUuid).orElseThrow(() -> new StudyException(NOT_FOUND, STUDY_NOT_FOUND));
    }

    private LoadFlowParameters getCommonParameters(StudyEntity studyEntity) {
        UUID loadFlowParamsUuid = loadFlowRestService.getLoadFlowParametersOrDefaultsUuid(studyEntity);
        return loadFlowRestService.getCommonParameters(loadFlowParamsUuid);
    }
}
