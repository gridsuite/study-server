/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller.stateestimation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.gridsuite.study.server.StudyApi;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.stateestimation.StateEstimationService;
import org.gridsuite.study.server.utils.QuotaRunner;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_FILTERS;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_GLOBAL_FILTERS;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_SORT;
import static org.gridsuite.study.server.dto.ComputationType.STATE_ESTIMATION;
import static org.gridsuite.study.server.nodeactivity.NodeActivityType.COMPUTE;

/**
 * @author Bassel El Cheikh <bassel.el-cheikh_externe at rte-france.com>
 */

@RestController
@RequestMapping(value = "/" + StudyApi.API_VERSION + "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/state-estimation")
@Tag(name = "Study server - State estimation")
public class StateEstimationController {
    private final StudyService studyService;
    private final RootNetworkNodeInfoService rootNetworkNodeInfoService;
    private final StateEstimationService stateEstimationService;
    private final NodeActivityRunnerService nodeActivityRunnerService;
    private final NetworkModificationTreeService networkModificationTreeService;

    public StateEstimationController(StudyService studyService, RootNetworkNodeInfoService rootNetworkNodeInfoService,
                                     StateEstimationService stateEstimationService, NodeActivityRunnerService nodeActivityRunnerService,
                                     NetworkModificationTreeService networkModificationTreeService) {
        this.studyService = studyService;
        this.rootNetworkNodeInfoService = rootNetworkNodeInfoService;
        this.stateEstimationService = stateEstimationService;
        this.nodeActivityRunnerService = nodeActivityRunnerService;
        this.networkModificationTreeService = networkModificationTreeService;
    }

    @PostMapping(value = "/run")
    @Operation(summary = "run state estimation on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The state estimation has started")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> runStateEstimation(@Parameter(description = "studyUuid") @PathVariable("studyUuid") UUID studyUuid,
                                                   @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                   @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid,
                                                   @RequestParam(name = "debug", required = false, defaultValue = "false") boolean debug) {
        networkModificationTreeService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        QuotaRunner.runComputationWithQuota(studyService, STATE_ESTIMATION, userId, quotaId ->
            nodeActivityRunnerService.runWith(COMPUTE, studyUuid, rootNetworkUuid, List.of(nodeUuid),
                () -> stateEstimationService.runStateEstimation(studyUuid, nodeUuid, rootNetworkUuid, userId, debug, quotaId)));
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/result")
    @Operation(summary = "Get a state estimation result on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The state estimation result"),
        @ApiResponse(responseCode = "204", description = "No state estimation has been done yet"),
        @ApiResponse(responseCode = "404", description = "The state estimation has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getStateEstimationResult(@Parameter(description = "study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                           @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                           @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid) {
        String result = rootNetworkNodeInfoService.getStateEstimationResult(nodeUuid, rootNetworkUuid);
        return result != null ? ResponseEntity.ok().body(result) :
                ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/measurements", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the state estimation measurements of a study node, restricted by global filters only")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The state estimation measurements"),
        @ApiResponse(responseCode = "204", description = "No state estimation has been done yet"),
        @ApiResponse(responseCode = "400", description = "Invalid global filters, or column filters/sort supplied"),
        @ApiResponse(responseCode = "404", description = "The study, root network, node or state estimation has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getStateEstimationMeasurements(@Parameter(description = "study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                 @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                 @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                 @Parameter(description = "Global filters, as one JSON object")
                                                                 @RequestParam(name = QUERY_PARAM_GLOBAL_FILTERS, required = false) String globalFilters,
                                                                 @Parameter(hidden = true) HttpServletRequest request) {
        if (request.getParameterMap().containsKey(QUERY_PARAM_FILTERS) || request.getParameterMap().containsKey(QUERY_PARAM_SORT)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only global filters are supported on state estimation measurements");
        }
        networkModificationTreeService.assertIsRootNetworkAndNodeInStudy(studyUuid, rootNetworkUuid, nodeUuid);
        String measurements = stateEstimationService.getStateEstimationMeasurements(nodeUuid, rootNetworkUuid, globalFilters);
        return measurements != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(measurements) :
                ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/status")
    @Operation(summary = "Get the state estimation status on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The state estimation status"),
        @ApiResponse(responseCode = "204", description = "No state estimation has been done yet"),
        @ApiResponse(responseCode = "404", description = "The state estimation status has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getStateEstimationStatus(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                           @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                           @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid) {
        String status = rootNetworkNodeInfoService.getStateEstimationStatus(nodeUuid, rootNetworkUuid);
        return status != null ? ResponseEntity.ok().body(status) : ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/stop")
    @Operation(summary = "stop state estimation on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The state estimation has been stopped")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> stopStateEstimation(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                    @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                    @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        rootNetworkNodeInfoService.stopStateEstimation(studyUuid, nodeUuid, rootNetworkUuid, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/results/{resultUuid}/download-debug-file")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Resource> downloadDebugFile(@PathVariable("studyUuid") UUID studyUuid, @PathVariable("resultUuid") UUID resultUuid) {
        return stateEstimationService.downloadDebugFile(resultUuid);
    }
}
