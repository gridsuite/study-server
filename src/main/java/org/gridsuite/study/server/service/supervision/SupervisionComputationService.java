/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.supervision;

import org.gridsuite.study.server.dto.ComputationType;
import org.gridsuite.study.server.networkmodificationtree.entities.RootNetworkNodeInfoEntity;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkNodeInfoRepository;
import org.gridsuite.study.server.service.ReportService;
import org.gridsuite.study.server.service.asymmetricalload.AsymmetricalLoadRestService;
import org.gridsuite.study.server.service.dynamicmargincalculation.DynamicMarginCalculationRestService;
import org.gridsuite.study.server.service.dynamicsecurityanalysis.DynamicSecurityAnalysisRestService;
import org.gridsuite.study.server.service.dynamicsimulation.DynamicSimulationRestService;
import org.gridsuite.study.server.service.loadflow.LoadFlowInvalidationService;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.logicalcontrols.LogicalControlsRestService;
import org.gridsuite.study.server.service.pccmin.PccMinRestService;
import org.gridsuite.study.server.service.securityanalysis.SecurityAnalysisRestService;
import org.gridsuite.study.server.service.sensitivityanalysis.SensitivityAnalysisRestService;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitRestService;
import org.gridsuite.study.server.service.stateestimation.StateEstimationRestService;
import org.gridsuite.study.server.service.voltageinit.VoltageInitRestService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.gridsuite.study.server.service.supervision.SupervisionConstants.SUPERVISION_USER;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
@MainService
public class SupervisionComputationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(SupervisionComputationService.class);
    private static final String DELETION_LOG_MESSAGE = "{} results deletion for all studies : {} seconds";

    private final RootNetworkNodeInfoRepository rootNetworkNodeInfoRepository;
    private final ReportService reportService;
    private final LoadFlowRestService loadFlowRestService;
    private final DynamicSimulationRestService dynamicSimulationRestService;
    private final DynamicSecurityAnalysisRestService dynamicSecurityAnalysisRestService;
    private final DynamicMarginCalculationRestService dynamicMarginCalculationRestService;
    private final SecurityAnalysisRestService securityAnalysisRestService;
    private final SensitivityAnalysisRestService sensitivityAnalysisRestService;
    private final ShortCircuitRestService shortCircuitRestService;
    private final VoltageInitRestService voltageInitRestService;
    private final StateEstimationRestService stateEstimationRestService;
    private final PccMinRestService pccMinRestService;
    private final AsymmetricalLoadRestService asymmetricalLoadRestService;
    private final LogicalControlsRestService logicalControlsRestService;
    private final LoadFlowInvalidationService loadFlowInvalidationService;

    public SupervisionComputationService(RootNetworkNodeInfoRepository rootNetworkNodeInfoRepository,
                                         ReportService reportService,
                                         LoadFlowRestService loadFlowRestService,
                                         DynamicSimulationRestService dynamicSimulationRestService,
                                         DynamicSecurityAnalysisRestService dynamicSecurityAnalysisRestService,
                                         DynamicMarginCalculationRestService dynamicMarginCalculationRestService,
                                         SecurityAnalysisRestService securityAnalysisRestService,
                                         SensitivityAnalysisRestService sensitivityAnalysisRestService,
                                         ShortCircuitRestService shortCircuitRestService,
                                         VoltageInitRestService voltageInitRestService,
                                         StateEstimationRestService stateEstimationRestService,
                                         PccMinRestService pccMinRestService,
                                         AsymmetricalLoadRestService asymmetricalLoadRestService,
                                         LogicalControlsRestService logicalControlsRestService,
                                         LoadFlowInvalidationService loadFlowInvalidationService) {
        this.rootNetworkNodeInfoRepository = rootNetworkNodeInfoRepository;
        this.reportService = reportService;
        this.loadFlowRestService = loadFlowRestService;
        this.dynamicSimulationRestService = dynamicSimulationRestService;
        this.dynamicSecurityAnalysisRestService = dynamicSecurityAnalysisRestService;
        this.dynamicMarginCalculationRestService = dynamicMarginCalculationRestService;
        this.securityAnalysisRestService = securityAnalysisRestService;
        this.sensitivityAnalysisRestService = sensitivityAnalysisRestService;
        this.shortCircuitRestService = shortCircuitRestService;
        this.voltageInitRestService = voltageInitRestService;
        this.stateEstimationRestService = stateEstimationRestService;
        this.pccMinRestService = pccMinRestService;
        this.asymmetricalLoadRestService = asymmetricalLoadRestService;
        this.logicalControlsRestService = logicalControlsRestService;
        this.loadFlowInvalidationService = loadFlowInvalidationService;
    }

    @Transactional
    public Integer deleteComputationResults(ComputationType computationType, boolean dryRun) {
        return switch (computationType) {
            case LOAD_FLOW -> dryRun ? loadFlowRestService.getLoadFlowResultsCount() : deleteLoadflowResults();
            case DYNAMIC_SIMULATION ->
                dryRun ? dynamicSimulationRestService.getResultsCount() : deleteDynamicSimulationResults();
            case DYNAMIC_SECURITY_ANALYSIS ->
                dryRun ? dynamicSecurityAnalysisRestService.getResultsCount() : deleteDynamicSecurityAnalysisResults();
            case DYNAMIC_MARGIN_CALCULATION ->
                dryRun ? dynamicMarginCalculationRestService.getResultsCount() : deleteDynamicMarginCalculationResults();
            case SECURITY_ANALYSIS ->
                dryRun ? securityAnalysisRestService.getSecurityAnalysisResultsCount() : deleteSecurityAnalysisResults();
            case SENSITIVITY_ANALYSIS ->
                dryRun ? sensitivityAnalysisRestService.getSensitivityAnalysisResultsCount() : deleteSensitivityAnalysisResults();
            case SHORT_CIRCUIT, SHORT_CIRCUIT_ONE_BUS ->
                dryRun ? shortCircuitRestService.getShortCircuitResultsCount() : deleteShortcircuitResults();
            case VOLTAGE_INITIALIZATION ->
                dryRun ? voltageInitRestService.getVoltageInitResultsCount() : deleteVoltageInitResults();
            case STATE_ESTIMATION ->
                dryRun ? stateEstimationRestService.getStateEstimationResultsCount() : deleteStateEstimationResults();
            case PCC_MIN ->
                dryRun ? pccMinRestService.getPccMinResultsCount() : deletePccMinResults();
            case ASYMMETRICAL_LOAD ->
                dryRun ? asymmetricalLoadRestService.getAsymmetricalLoadResultsCount() : deleteAsymmetricalLoadResults();
            case LOGICAL_CONTROLS ->
                dryRun ? logicalControlsRestService.getLogicalControlsResultsCount() : deleteLogicalControlsResults();
        };
    }

    private Integer deleteLoadflowResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByLoadFlowResultUuidNotNull();
        List<UUID> studyUuids = rootNetworkNodeInfoEntities.stream()
            .map(rootNetworkNodeInfo -> rootNetworkNodeInfo.getRootNetwork().getStudy().getId())
            .distinct()
            .toList();
        studyUuids.forEach(loadFlowInvalidationService::invalidateAllStudyLoadFlowStatus);
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.LOAD_FLOW, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteDynamicSimulationResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByDynamicSimulationResultUuidNotNull();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> rootNetworkNodeInfo.setDynamicSimulationResultUuid(null));
        dynamicSimulationRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.DYNAMIC_SIMULATION, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteDynamicSecurityAnalysisResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByDynamicSecurityAnalysisResultUuidNotNull();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> rootNetworkNodeInfo.setDynamicSecurityAnalysisResultUuid(null));
        dynamicSecurityAnalysisRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.DYNAMIC_SECURITY_ANALYSIS, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteDynamicMarginCalculationResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByDynamicMarginCalculationResultUuidNotNull();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> rootNetworkNodeInfo.setDynamicMarginCalculationResultUuid(null));
        dynamicMarginCalculationRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.DYNAMIC_MARGIN_CALCULATION, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteSecurityAnalysisResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllBySecurityAnalysisResultUuidNotNull();
        List<UUID> reportsToDelete = new ArrayList<>();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
            rootNetworkNodeInfo.setSecurityAnalysisResultUuid(null);
            reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.SECURITY_ANALYSIS.name()));
            rootNetworkNodeInfo.getComputationReports().remove(ComputationType.SECURITY_ANALYSIS.name());
        });
        reportService.deleteReports(reportsToDelete);
        securityAnalysisRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.SECURITY_ANALYSIS, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteSensitivityAnalysisResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllBySensitivityAnalysisResultUuidNotNull();
        List<UUID> reportsToDelete = new ArrayList<>();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
            rootNetworkNodeInfo.setSensitivityAnalysisResultUuid(null);
            reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.SENSITIVITY_ANALYSIS.name()));
            rootNetworkNodeInfo.getComputationReports().remove(ComputationType.SENSITIVITY_ANALYSIS.name());
        });
        reportService.deleteReports(reportsToDelete);
        sensitivityAnalysisRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.SENSITIVITY_ANALYSIS, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteShortcircuitResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> allBusesRootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByShortCircuitAnalysisResultUuidNotNull();
        if (!allBusesRootNetworkNodeInfoEntities.isEmpty()) {
            List<UUID> reportsToDelete = new ArrayList<>();
            allBusesRootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
                rootNetworkNodeInfo.setShortCircuitAnalysisResultUuid(null);
                reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.SHORT_CIRCUIT.name()));
                rootNetworkNodeInfo.getComputationReports().remove(ComputationType.SHORT_CIRCUIT.name());
            });
            reportService.deleteReports(reportsToDelete);
        }

        List<RootNetworkNodeInfoEntity> oneBusRootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByOneBusShortCircuitAnalysisResultUuidNotNull();
        if (!oneBusRootNetworkNodeInfoEntities.isEmpty()) {
            List<UUID> reportsToDelete = new ArrayList<>();
            oneBusRootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
                rootNetworkNodeInfo.setOneBusShortCircuitAnalysisResultUuid(null);
                reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.SHORT_CIRCUIT_ONE_BUS.name()));
                rootNetworkNodeInfo.getComputationReports().remove(ComputationType.SHORT_CIRCUIT_ONE_BUS.name());
            });
            reportService.deleteReports(reportsToDelete);
        }

        shortCircuitRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.SHORT_CIRCUIT, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return (int) Stream.concat(allBusesRootNetworkNodeInfoEntities.stream(), oneBusRootNetworkNodeInfoEntities.stream())
            .map(RootNetworkNodeInfoEntity::getId)
            .distinct()
            .count();
    }

    private Integer deleteVoltageInitResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByVoltageInitResultUuidNotNull();
        if (!rootNetworkNodeInfoEntities.isEmpty()) {
            List<UUID> reportsToDelete = new ArrayList<>();
            rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
                rootNetworkNodeInfo.setVoltageInitResultUuid(null);
                reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.VOLTAGE_INITIALIZATION.name()));
                rootNetworkNodeInfo.getComputationReports().remove(ComputationType.VOLTAGE_INITIALIZATION.name());
            });
            reportService.deleteReports(reportsToDelete);
        }
        voltageInitRestService.deleteAllResults(SUPERVISION_USER);
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.VOLTAGE_INITIALIZATION, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteStateEstimationResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByStateEstimationResultUuidNotNull();
        List<UUID> reportsToDelete = new ArrayList<>();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
            rootNetworkNodeInfo.setStateEstimationResultUuid(null);
            reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.STATE_ESTIMATION.name()));
            rootNetworkNodeInfo.getComputationReports().remove(ComputationType.STATE_ESTIMATION.name());
        });
        reportService.deleteReports(reportsToDelete);
        stateEstimationRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.STATE_ESTIMATION, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deletePccMinResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByPccMinResultUuidNotNull();
        List<UUID> reportsToDelete = new ArrayList<>();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
            rootNetworkNodeInfo.setPccMinResultUuid(null);
            reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.PCC_MIN.name()));
            rootNetworkNodeInfo.getComputationReports().remove(ComputationType.PCC_MIN.name());
        });
        reportService.deleteReports(reportsToDelete);
        pccMinRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.PCC_MIN, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteAsymmetricalLoadResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByAsymmetricalLoadResultUuidNotNull();
        List<UUID> reportsToDelete = new ArrayList<>();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
            rootNetworkNodeInfo.setAsymmetricalLoadResultUuid(null);
            reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.ASYMMETRICAL_LOAD.name()));
            rootNetworkNodeInfo.getComputationReports().remove(ComputationType.ASYMMETRICAL_LOAD.name());
        });
        reportService.deleteReports(reportsToDelete);
        asymmetricalLoadRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.ASYMMETRICAL_LOAD, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }

    private Integer deleteLogicalControlsResults() {
        AtomicReference<Long> startTime = new AtomicReference<>(System.nanoTime());
        List<RootNetworkNodeInfoEntity> rootNetworkNodeInfoEntities = rootNetworkNodeInfoRepository.findAllByLogicalControlsResultUuidNotNull();
        List<UUID> reportsToDelete = new ArrayList<>();
        rootNetworkNodeInfoEntities.forEach(rootNetworkNodeInfo -> {
            rootNetworkNodeInfo.setLogicalControlsResultUuid(null);
            reportsToDelete.add(rootNetworkNodeInfo.getComputationReports().get(ComputationType.LOGICAL_CONTROLS.name()));
            rootNetworkNodeInfo.getComputationReports().remove(ComputationType.LOGICAL_CONTROLS.name());
        });
        reportService.deleteReports(reportsToDelete);
        logicalControlsRestService.deleteAllResults();
        LOGGER.trace(DELETION_LOG_MESSAGE, ComputationType.LOGICAL_CONTROLS, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime.get()));
        return rootNetworkNodeInfoEntities.size();
    }
}
