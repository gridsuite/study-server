/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller.supervision;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.gridsuite.study.server.StudyApi;
import org.gridsuite.study.server.dto.supervision.SupervisionStudyInfos;
import org.gridsuite.study.server.service.supervision.SupervisionStudyService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@RestController
@RequestMapping(value = "/" + StudyApi.API_VERSION + "/supervision")
@Tag(name = "Study server - Supervision")
public class SupervisionStudyController {
    private final SupervisionStudyService supervisionStudyService;

    public SupervisionStudyController(SupervisionStudyService supervisionStudyService) {
        this.supervisionStudyService = supervisionStudyService;
    }

    @GetMapping(value = "/root-networks")
    @Operation(summary = "Get all the root networks uuids")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of all the root networks uuids")})
    @PreAuthorize("true")
    public ResponseEntity<List<UUID>> getAllRootNetworks() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(supervisionStudyService.getAllRootNetworksUuids());
    }

    @DeleteMapping(value = "/root-networks/{rootNetworkUuid}")
    @Operation(summary = "Delete a root network")
    @ApiResponse(responseCode = "200", description = "Root network deleted")
    @PreAuthorize("true")
    public ResponseEntity<Void> deleteRootNetwork(@PathVariable("rootNetworkUuid") UUID rootNetworkUuid) {
        supervisionStudyService.deleteRootNetwork(rootNetworkUuid);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies")
    @Operation(summary = "Get supervision information for all studies")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of supervision information for all studies")})
    @PreAuthorize("true")
    public ResponseEntity<List<SupervisionStudyInfos>> getAllStudiesBasicData() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(supervisionStudyService.getSupervisionStudiesInfos());
    }

    @PostMapping(value = "/studies/{studyUuid}/network-modifications/sharing-links/recreate")
    @Operation(summary = "Trigger recreation of network-modification sharing links for a study")
    @ApiResponse(responseCode = "200", description = "Network-modification sharing links recreation requested")
    @PreAuthorize("true")
    public ResponseEntity<Void> recreateNetworkModificationSharingLinks(@PathVariable("studyUuid") UUID studyUuid,
                                                                        @RequestHeader("userId") String userId) {
        supervisionStudyService.recreateNetworkModificationSharingLinks(studyUuid, userId);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping(value = "/studies/{studyUuid}/nodes/builds")
    @Operation(summary = "Invalidate node builds for the given study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "all built nodes for the given study have been invalidated")})
    @PreAuthorize("true")
    public ResponseEntity<Void> invalidateAllNodesBuilds(@PathVariable("studyUuid") UUID studyUuid) {
        supervisionStudyService.unbuildAllNodes(studyUuid);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/loaded")
    @Operation(summary = "Get the study uuids whose network is currently loaded")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of the study uuids whose network is currently loaded")})
    @PreAuthorize("true")
    public ResponseEntity<List<UUID>> getLoadedStudies(@Parameter(description = "Study uuids to filter") @RequestParam("ids") List<UUID> studyUuids) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(supervisionStudyService.getLoadedStudyUuids(studyUuids));
    }
}
