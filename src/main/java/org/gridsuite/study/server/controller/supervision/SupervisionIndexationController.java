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
import org.gridsuite.study.server.service.supervision.SupervisionIndexationService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@RestController
@RequestMapping(value = "/" + StudyApi.API_VERSION + "/supervision")
@Tag(name = "Study server - Supervision")
public class SupervisionIndexationController {
    private final SupervisionIndexationService supervisionIndexationService;

    public SupervisionIndexationController(SupervisionIndexationService supervisionIndexationService) {
        this.supervisionIndexationService = supervisionIndexationService;
    }

    @GetMapping(value = "/elasticsearch-host")
    @Operation(summary = "get the elasticsearch address")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "the elasticsearch address")})
    @PreAuthorize("true")
    public ResponseEntity<String> getElasticsearchHost() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(supervisionIndexationService.getElasticsearchHost());
    }

    @GetMapping(value = "/studies/index-name")
    @Operation(summary = "get the indexed studies index name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed studies index name")})
    @PreAuthorize("true")
    public ResponseEntity<String> getIndexedStudiesIndexName() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(supervisionIndexationService.getStudyIndexName());
    }

    @GetMapping(value = "/equipments/index-name")
    @Operation(summary = "get the indexed equipments index name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed equipments index name")})
    @PreAuthorize("true")
    public ResponseEntity<String> getIndexedEquipmentsIndexName() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(supervisionIndexationService.getEquipmentsIndexName());
    }

    @GetMapping(value = "/tombstoned-equipments/index-name")
    @Operation(summary = "get the indexed tombstoned equipments index name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed tombstoned equipments index name")})
    @PreAuthorize("true")
    public ResponseEntity<String> getIndexedTombstonedEquipmentsIndexName() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(supervisionIndexationService.getTombstonedEquipmentsIndexName());
    }

    @GetMapping(value = "/studies/indexation-count")
    @Operation(summary = "get indexed studies count")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed studies count")})
    @PreAuthorize("true")
    public ResponseEntity<String> getIndexedStudiesCount() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(Long.toString(supervisionIndexationService.getIndexedStudiesCount()));
    }

    @GetMapping(value = "/equipments/indexation-count")
    @Operation(summary = "get indexed equipments count for all studies")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Indexed equipments count")})
    @PreAuthorize("true")
    public ResponseEntity<String> getIndexedEquipmentsCount() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(Long.toString(supervisionIndexationService.getIndexedEquipmentsCount()));
    }

    @GetMapping(value = "/tombstoned-equipments/indexation-count")
    @Operation(summary = "get indexed tombstoned equipments count for all studies")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Tombstoned equipments count")})
    @PreAuthorize("true")
    public ResponseEntity<String> getIndexedTombstonedEquipmentsCount() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN)
            .body(Long.toString(supervisionIndexationService.getIndexedTombstonedEquipmentsCount()));
    }

    @GetMapping(value = "/orphan_indexed_network_uuids")
    @Operation(summary = "Get all orphan indexed equipments network uuids")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of orphan indexed equipments network uuids")})
    @PreAuthorize("true")
    public ResponseEntity<List<UUID>> getOrphanIndexedEquipments() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(supervisionIndexationService.getOrphanIndexedEquipments());
    }

    @DeleteMapping(value = "/studies/{networkUuid}/indexed-equipments-by-network-uuid")
    @Operation(summary = "delete indexed equipments and tombstoned equipments for the given networkUuid")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "all indexed equipments and tombstoned equipments for the given networkUuid have been deleted")})
    @PreAuthorize("true")
    public ResponseEntity<Long> deleteNetworkUuidIndexedEquipmentsAndTombstoned(@PathVariable("networkUuid") UUID networkUuid) {
        supervisionIndexationService.deleteNetworkUuidIndexedEquipmentsAndTombstoned(networkUuid);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/indices")
    @Operation(summary = "Recreate all Elasticsearch study indices")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Elasticsearch study indices recreated successfully"),
        @ApiResponse(responseCode = "500", description = "Failed to recreate Elasticsearch indices")
    })
    @PreAuthorize("true")
    public ResponseEntity<Void> recreateStudyIndices() {
        supervisionIndexationService.recreateStudyIndices();
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/reindex")
    @Operation(summary = "reindex the study")
    @ApiResponse(responseCode = "200", description = "Study reindexed")
    @PreAuthorize("true")
    public ResponseEntity<Void> reindexStudy(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid) {
        supervisionIndexationService.reindexStudy(studyUuid);
        return ResponseEntity.ok().build();
    }
}
