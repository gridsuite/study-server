/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.powsybl.iidm.network.ThreeSides;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.commons.lang3.StringUtils;
import org.gridsuite.filter.globalfilter.GlobalFilter;
import org.gridsuite.filter.utils.EquipmentType;
import org.gridsuite.study.server.StudyApi;
import org.gridsuite.study.server.dto.*;
import org.gridsuite.study.server.dto.elasticsearch.EquipmentInfos;
import org.gridsuite.study.server.dto.modification.*;
import org.gridsuite.study.server.dto.networkexport.ExportNetworkStatus;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.gridsuite.study.server.dto.sequence.NodeSequenceType;
import org.gridsuite.study.server.dto.studyexport.TreeExportInfos;
import org.gridsuite.study.server.elasticsearch.EquipmentInfosService;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.exception.PartialResultException;
import org.gridsuite.study.server.networkmodificationtree.dto.*;
import org.gridsuite.study.server.nodeactivity.*;
import org.gridsuite.study.server.service.*;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.util.Pair;
import org.springframework.http.*;
import org.springframework.lang.NonNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;

import java.beans.PropertyEditorSupport;
import java.util.*;
import java.util.stream.Stream;

import static org.gridsuite.study.server.StudyConstants.*;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.MOVE_NETWORK_MODIFICATION_FORBIDDEN;
import static org.gridsuite.study.server.nodeactivity.NodeActivityType.*;

/**
 * @author Abdelsalem Hedhili <abdelsalem.hedhili at rte-france.com>
 * @author Franck Lecuyer <franck.lecuyer at rte-france.com>
 */
@RestController
@RequestMapping(value = "/" + StudyApi.API_VERSION)
@Tag(name = "Study server")
public class StudyController {
    private final StudyService studyService;
    private final NetworkService networkStoreService;
    private final NetworkModificationTreeService networkModificationTreeService;
    private final SingleLineDiagramService singleLineDiagramService;
    private final NetworkConversionService networkConversionService;
    private final CaseService caseService;
    private final RemoteServicesInspector remoteServicesInspector;
    private final RootNetworkService rootNetworkService;
    private final NodeActivityRunnerService nodeActivityRunnerService;
    private final NetworkModificationActivityRunnerService networkModificationActivityRunnerService;
    private final NodeActivityService nodeActivityService;
    private final StudyExportService studyExportService;
    private final StudyImportService studyImportService;
    private final NetworkModificationService networkModificationService;

    public StudyController(StudyService studyService,
                           NetworkService networkStoreService,
                           NetworkModificationTreeService networkModificationTreeService,
                           SingleLineDiagramService singleLineDiagramService,
                           NetworkConversionService networkConversionService,
                           CaseService caseService,
                           RemoteServicesInspector remoteServicesInspector,
                           RootNetworkService rootNetworkService,
                           NodeActivityRunnerService nodeActivityRunnerService,
                           NetworkModificationActivityRunnerService networkModificationActivityRunnerService,
                           NodeActivityService nodeActivityService,
                           StudyExportService studyExportService,
                           StudyImportService studyImportService,
                           NetworkModificationService networkModificationService) {
        this.nodeActivityService = nodeActivityService;
        this.studyService = studyService;
        this.networkModificationTreeService = networkModificationTreeService;
        this.networkStoreService = networkStoreService;
        this.singleLineDiagramService = singleLineDiagramService;
        this.networkConversionService = networkConversionService;
        this.caseService = caseService;
        this.remoteServicesInspector = remoteServicesInspector;
        this.rootNetworkService = rootNetworkService;
        this.nodeActivityRunnerService = nodeActivityRunnerService;
        this.networkModificationActivityRunnerService = networkModificationActivityRunnerService;
        this.studyExportService = studyExportService;
        this.studyImportService = studyImportService;
        this.networkModificationService = networkModificationService;
    }

    @InitBinder
    public void initBinder(WebDataBinder webdataBinder) {
        webdataBinder.registerCustomEditor(EquipmentInfosService.FieldSelector.class,
            new MyEnumConverter<>(EquipmentInfosService.FieldSelector.class));
        webdataBinder.registerCustomEditor(ModificationType.class, new MyModificationTypeConverter());
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/case/name")
    @Operation(summary = "Get study case name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The study case name"),
                           @ApiResponse(responseCode = "204", description = "The study has no case name attached")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getStudyCaseName(@PathVariable("studyUuid") UUID studyUuid, @PathVariable("rootNetworkUuid") UUID rootNetworkUuid) {
        String studyCaseName = rootNetworkService.getCaseName(rootNetworkUuid);
        return StringUtils.isEmpty(studyCaseName) ? ResponseEntity.noContent().build() : ResponseEntity.ok().body(studyCaseName);
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/import-parameters", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the import parameters stored for a root network, used to (re)create its network")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The root network import parameters"),
                           @ApiResponse(responseCode = "404", description = "The root network doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Map<String, Object>> getRootNetworkImportParameters(@PathVariable("studyUuid") UUID studyUuid, @PathVariable("rootNetworkUuid") UUID rootNetworkUuid) {
        rootNetworkService.assertIsRootNetworkInStudy(studyUuid, rootNetworkUuid);
        return ResponseEntity.ok().body(rootNetworkService.getImportParameters(rootNetworkUuid));
    }

    @GetMapping(value = "/study_creation_requests")
    @Operation(summary = "Get all study creation requests for a user")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of study creation requests")})
    @PreAuthorize("true")
    public ResponseEntity<List<BasicStudyInfos>> getStudyCreationRequestList() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getStudiesCreationRequests());
    }

    @GetMapping(value = "/studies/metadata")
    @Operation(summary = "Get studies metadata")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of studies metadata")})
    @PreAuthorize("@authorizationService.canRead(#uuids)")
    public ResponseEntity<List<CreatedStudyBasicInfos>> getStudyListMetadata(@RequestParam("ids") List<UUID> uuids) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getStudiesMetadata(uuids));
    }

    @PostMapping(value = "/studies/cases/{caseUuid}")
    @Operation(summary = "create a study from an existing case")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The id of the network imported"),
        @ApiResponse(responseCode = "409", description = "The study already exists or the case doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#caseUuid)")
    public ResponseEntity<BasicStudyInfos> createStudy(@PathVariable("caseUuid") UUID caseUuid,
                                                       @RequestParam(value = CASE_FORMAT) String caseFormat,
                                                       @RequestParam(required = false, value = "studyUuid") UUID studyUuid,
                                                       @RequestParam(required = false, value = "duplicateCase", defaultValue = "false") Boolean duplicateCase,
                                                       @RequestParam(required = false, value = "firstRootNetworkName", defaultValue = "") String firstRootNetworkName,
                                                       @RequestBody(required = false) Map<String, Object> importParameters) {
        caseService.assertCaseExists(caseUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        BasicStudyInfos createStudy = studyService.createStudy(caseUuid, userId, studyUuid, importParameters, duplicateCase, caseFormat, firstRootNetworkName);
        return ResponseEntity.ok().body(createStudy);
    }

    @PostMapping(value = "/studies/{studyUuid}/unload")
    @Operation(summary = "Invalidate all node tree, clean stashed elements and delete root networks")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "study has been unloaded")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> unloadStudy(@PathVariable("studyUuid") UUID studyUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.unloadStudy(studyUuid, userId);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/duplicate")
    @Operation(summary = "create a study from an existing one")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The study was successfully created"),
        @ApiResponse(responseCode = "404", description = "The source study doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyId)")
    public ResponseEntity<UUID> duplicateStudy(@PathVariable("studyUuid") UUID studyId) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        UUID newStudyId = studyService.duplicateStudy(studyId, userId);
        return newStudyId != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(newStudyId) :
                ResponseEntity.notFound().build();
    }

    @GetMapping(value = "/studies/{studyUuid}")
    @Operation(summary = "get a study")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The study information"),
        @ApiResponse(responseCode = "404", description = "The study doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<CreatedStudyBasicInfos> getStudy(@PathVariable("studyUuid") UUID studyUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getStudyInfos(studyUuid));
    }

    @DeleteMapping(value = "/studies/{studyUuid}")
    @Operation(summary = "delete the study")
    @ApiResponse(responseCode = "200", description = "Study deleted")
    @PreAuthorize("@authorizationService.canDelete(#studyUuid)")
    public ResponseEntity<Void> deleteStudy(@PathVariable("studyUuid") UUID studyUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.deleteStudyIfNotCreationInProgress(studyUuid, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks")
    @Operation(summary = "Get root networks for study")
    @ApiResponse(responseCode = "200", description = "List of root networks")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<BasicRootNetworkInfos>> getRootNetworks(@PathVariable("studyUuid") UUID studyUuid) {
        return ResponseEntity.ok().body(studyService.getAllBasicRootNetworkInfos(studyUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks")
    @Operation(summary = "Create root network for study")
    @ApiResponse(responseCode = "200", description = "Root network created")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<RootNetworkRequestInfos> createRootNetwork(@PathVariable("studyUuid") UUID studyUuid,
                                                                     @RequestBody RootNetworkInfos rootNetworkInfos) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return ResponseEntity.ok().body(studyService.createRootNetworkRequest(studyUuid, rootNetworkInfos, userId));
    }

    @PutMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}")
    @Operation(summary = "update root network case")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The case is updated for a root network")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateRootNetwork(@PathVariable("studyUuid") UUID studyUuid,
                                                  @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                  @RequestBody RootNetworkInfos rootNetworkInfos) {
        caseService.assertCaseExists(rootNetworkInfos.getCaseInfos() != null ? rootNetworkInfos.getCaseInfos().getOriginalCaseUuid() : null);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        if (rootNetworkInfos.hasCaseToImport()) {
            // the reimport unbuilds the whole tree of this root network, so it is held on the root node
            UUID rootNodeUuid = networkModificationTreeService.getStudyRootNodeUuid(studyUuid);
            nodeActivityRunnerService.runWith(REIMPORT_CASE, studyUuid, rootNetworkUuid, List.of(rootNodeUuid),
                () -> studyService.updateRootNetworkRequest(studyUuid, rootNetworkInfos, userId));
        } else {
            // only the basic infos (name, tag) are updated, the tree is left untouched
            studyService.updateRootNetworkRequest(studyUuid, rootNetworkInfos, userId);
        }
        return ResponseEntity.ok().build();
    }

    @RequestMapping(method = RequestMethod.HEAD, value = "/studies/{studyUuid}/root-networks", params = {"name"})
    @Operation(summary = "Check if a root network already exists")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The root network exists"),
        @ApiResponse(responseCode = "204", description = "The root network doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Void> rootNetworkExists(@PathVariable("studyUuid") UUID studyUuid,
                                              @RequestParam("name") String rootNetworkName) {
        HttpStatus status = rootNetworkService.isRootNetworkNameExistsInStudy(studyUuid, rootNetworkName) ? HttpStatus.OK : HttpStatus.NO_CONTENT;
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).build();
    }

    @RequestMapping(method = RequestMethod.HEAD, value = "/studies/{studyUuid}/root-networks", params = "tag")
    @Operation(summary = "Check if a root network with this tag already exists in the given study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The tag exists"),
        @ApiResponse(responseCode = "204", description = "The tag doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Void> rootNetworkTagExists(@PathVariable("studyUuid") UUID studyUuid,
                                                @RequestParam("tag") String rootNetworkTag) {
        HttpStatus status = rootNetworkService.isRootNetworkTagExistsInStudy(studyUuid, rootNetworkTag) ? HttpStatus.OK : HttpStatus.NO_CONTENT;
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/tags-naming-restrictions", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the tags the user may give to a new or renamed root network, restricted when the study" +
        " contains shared modifications the user cannot write on")
    @ApiResponse(responseCode = "200", description = "The root network tags naming restrictions were returned")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<RestrictionsOnTags> getRootNetworkTagsNamingRestrictions(@PathVariable("studyUuid") UUID studyUuid,
                                                                           @RequestHeader(HEADER_USER_ID) String userId) {
        return ResponseEntity.ok().body(studyService.getRootNetworkTagsNamingRestrictions(studyUuid, userId));
    }

    @DeleteMapping(value = "/studies/{studyUuid}/root-networks")
    @Operation(summary = "Delete root networks for study")
    @ApiResponse(responseCode = "200", description = "Root network deleted")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> deleteRootNetwork(@PathVariable("studyUuid") UUID studyUuid,
                                                    @RequestBody List<UUID> rootNetworksUuids) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.deleteRootNetworks(studyUuid, rootNetworksUuids, userId);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{targetStudyUuid}/tree/nodes", params = {"nodeToCopyUuid", "referenceNodeUuid", "insertMode"})
    @Operation(summary = "duplicate a node")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node was successfully created"),
        @ApiResponse(responseCode = "403", description = "The node can't be copied above the root node"),
        @ApiResponse(responseCode = "404", description = "The source study or node doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#targetStudyUuid) and @authorizationService.canRead(#sourceStudyUuid == null ? #targetStudyUuid : #sourceStudyUuid)")
    public ResponseEntity<Void> duplicateNode(@Parameter(description = "The study where we want to copy the node") @PathVariable("targetStudyUuid") UUID targetStudyUuid,
                                              @Parameter(description = "The copied node original study") @RequestParam(value = "sourceStudyUuid", required = false) UUID sourceStudyUuid,
                                              @Parameter(description = "The node we want to copy") @RequestParam("nodeToCopyUuid") UUID nodeToCopyUuid,
                                              @Parameter(description = "The reference node to where we want to paste") @RequestParam("referenceNodeUuid") UUID referenceNodeUuid,
                                              @Parameter(description = "The position where the node will be pasted relative to the reference node")
                                                  @RequestParam(name = "insertMode") InsertMode insertMode) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        //if the source study is not set we assume it's the same as the target study
        nodeActivityRunnerService.runWith(EDIT_TREE, targetStudyUuid, insertMode.isChild() ? List.of() : List.of(referenceNodeUuid),
            () -> studyService.duplicateStudyNode(sourceStudyUuid == null ? targetStudyUuid : sourceStudyUuid, targetStudyUuid, nodeToCopyUuid, referenceNodeUuid, insertMode, userId));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/nodes", params = {"nodeToCutUuid", "referenceNodeUuid", "insertMode"})
    @Operation(summary = "cut and paste a node")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node was successfully created"),
        @ApiResponse(responseCode = "403", description = "The node can't be copied above the root node nor around itself"),
        @ApiResponse(responseCode = "404", description = "The source study or node doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> cutAndPasteNode(@PathVariable("studyUuid") UUID studyUuid,
                                              @Parameter(description = "The node we want to cut") @RequestParam("nodeToCutUuid") UUID nodeToCutUuid,
                                              @Parameter(description = "The reference node to where we want to paste") @RequestParam("referenceNodeUuid") UUID referenceNodeUuid,
                                              @Parameter(description = "The position where the node will be pasted relative to the reference node")
                                                    @RequestParam(name = "insertMode") InsertMode insertMode) {
        studyService.assertIsNodeNotReadOnly(nodeToCutUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        // the node leaves its former parent, so its own children are reparented there whatever the insert mode
        List<UUID> heldNodes = Stream.concat(Stream.of(nodeToCutUuid), insertMode.isChild() ? Stream.empty() : Stream.of(referenceNodeUuid)).distinct().toList();
        nodeActivityRunnerService.runWith(EDIT_TREE, studyUuid, heldNodes,
            () -> studyService.moveStudyNode(studyUuid, nodeToCutUuid, referenceNodeUuid, insertMode, userId));
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/network")
    @Operation(summary = "check study root network existence")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The network does exist"),
        @ApiResponse(responseCode = "204", description = "The network doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<RootNetworkStatusInfos> checkNetworkExistence(@PathVariable("studyUuid") UUID studyUuid, @PathVariable("rootNetworkUuid") UUID rootNetworkUuid) {
        UUID networkUUID = rootNetworkService.getNetworkUuid(rootNetworkUuid);
        return ResponseEntity.ok().body(new RootNetworkStatusInfos(networkStoreService.doesNetworkExist(networkUUID),
                rootNetworkService.getRootNetworkLoadStatus(rootNetworkUuid)));
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{modificationUuid}/unshare")
    @Operation(summary = "Unshare a reference modification and copy the referenced composite in its place")
    @ApiResponse(responseCode = "200", description = "The reference modification has been replaced by a copy of its referenced composite")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> unshareModificationReference(
            @PathVariable("modificationUuid") UUID modificationUuid,
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("nodeUuid") UUID nodeUuid) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        nodeActivityRunnerService.runWith(UNSHARE_MODIFICATIONS, studyUuid, List.of(nodeUuid),
                () -> networkModificationService.unshareModificationReferences(studyUuid, Map.of(nodeUuid, List.of(modificationUuid)), userId));
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/unshare")
    @Operation(summary = "Unshare all the reference modifications of a node and copy the referenced composites in their place")
    @ApiResponse(responseCode = "200", description = "All the reference modifications from the node have been replaced by copies of their referenced composites")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> unshareAllModificationReferencesInNode(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("nodeUuid") UUID nodeUuid) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationService.unshareAllReferencesInNode(studyUuid, nodeUuid, userId);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/unshare")
    @Operation(summary = "Unshare all the reference modifications and copy the referenced composites in their place")
    @ApiResponse(responseCode = "200", description = "All the reference modifications from the study have been replaced by copies of their referenced composites")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> unshareAllModificationReferences(
            @PathVariable("studyUuid") UUID studyUuid) {
        studyService.assertIsStudyExist(studyUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationService.unshareAllReferencesInStudy(studyUuid, userId);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/network", params = {"caseUuid"})
    @Operation(summary = "recreate study network of a study from an existing case")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Study network recreation has started"),
        @ApiResponse(responseCode = "424", description = "The case doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid) and @authorizationService.canRead(#caseUuid)")
    public ResponseEntity<BasicStudyInfos> recreateNetworkFromCase(@PathVariable("studyUuid") UUID studyUuid,
                                                                 @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                 @RequestBody(required = false) Map<String, Object> importParameters,
                                                                 @RequestParam(value = "caseUuid") UUID caseUuid,
                                                                 @Parameter(description = "case format") @RequestParam(name = "caseFormat", required = false) String caseFormat) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.recreateNetwork(caseUuid, userId, studyUuid, rootNetworkUuid, caseFormat, importParameters);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/network")
    @Operation(summary = "recreate study network of a study from its case")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Study network recreation has started"),
        @ApiResponse(responseCode = "424", description = "The study's case doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<BasicStudyInfos> recreateStudyNetwork(@PathVariable("studyUuid") UUID studyUuid,
                                                                @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                @Parameter(description = "case format") @RequestParam(name = "caseFormat", required = false) String caseFormat
    ) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.recreateNetwork(userId, studyUuid, rootNetworkUuid, caseFormat);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/indexation/status")
    @Operation(summary = "check root network indexation")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The root network indexation status for a study"),
        @ApiResponse(responseCode = "204", description = "The root network indexation status doesn't exist"),
        @ApiResponse(responseCode = "404", description = "The root network or network doesn't exist")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> checkRootNetworkIndexationStatus(@PathVariable("studyUuid") UUID studyUuid, @PathVariable("rootNetworkUuid") UUID rootNetworkUuid) {
        String result = studyService.getRootNetworkIndexationStatus(studyUuid, rootNetworkUuid).name();
        return result != null ? ResponseEntity.ok().body(result) :
            ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/subtrees", params = {"subtreeToCutParentNodeUuid", "referenceNodeUuid"})
    @Operation(summary = "cut and paste a subtree")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The subtree was successfully created"),
        @ApiResponse(responseCode = "403", description = "The subtree can't be copied above the root node nor around itself"),
        @ApiResponse(responseCode = "404", description = "The source study or subtree doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> cutAndPasteNodeSubtree(@PathVariable("studyUuid") UUID studyUuid,
                                                @Parameter(description = "The parent node of the subtree we want to cut") @RequestParam("subtreeToCutParentNodeUuid") UUID subtreeToCutParentNodeUuid,
                                                @Parameter(description = "The reference node to where we want to paste") @RequestParam("referenceNodeUuid") UUID referenceNodeUuid) {
        studyService.assertIsNodeNotReadOnly(subtreeToCutParentNodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        // a subtree always attaches as a child at the destination, reparenting nothing there
        nodeActivityRunnerService.runWith(EDIT_TREE, studyUuid, List.of(subtreeToCutParentNodeUuid),
            () -> studyService.moveStudySubtree(studyUuid, subtreeToCutParentNodeUuid, referenceNodeUuid, userId));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/subtrees", params = {"subtreeToCopyParentNodeUuid", "referenceNodeUuid"})
    @Operation(summary = "duplicate a subtree")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The subtree was successfully created"),
        @ApiResponse(responseCode = "403", description = "The subtree can't be copied above the root node nor around itself"),
        @ApiResponse(responseCode = "404", description = "The source study or subtree doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#targetStudyUuid) and @authorizationService.canRead(#sourceStudyUuid)")
    public ResponseEntity<Void> duplicateSubtree(@Parameter(description = "The study where we want to copy the node") @PathVariable("studyUuid") UUID targetStudyUuid,
                                                 @Parameter(description = "The copied node original study") @RequestParam(value = "sourceStudyUuid") UUID sourceStudyUuid,
                                                 @Parameter(description = "The parent node of the subtree we want to cut")
                                                 @RequestParam("subtreeToCopyParentNodeUuid") UUID subtreeToCopyParentNodeUuid,
                                                 @Parameter(description = "The reference node to where we want to paste") @RequestParam("referenceNodeUuid") UUID referenceNodeUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        // added as a child of the reference, and the origin subtree is only read: nothing to hold
        studyService.duplicateStudySubtree(sourceStudyUuid, targetStudyUuid, subtreeToCopyParentNodeUuid, referenceNodeUuid, userId);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/svg")
    @Operation(summary = "get the voltage level diagram for the given network and voltage level")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The svg"),
        @ApiResponse(responseCode = "404", description = "The voltage level has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<byte[]> generateVoltageLevelDiagram(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("voltageLevelId") String voltageLevelId,
            @RequestBody Map<String, Object> sldRequestInfos) {
        byte[] result = studyService.generateVoltageLevelSvg(
                voltageLevelId,
                nodeUuid,
                rootNetworkUuid,
                sldRequestInfos);
        return result != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(result) :
            ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/svg-and-metadata")
    @Operation(summary = "get the voltage level diagram for the given network and voltage level")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The svg and metadata"),
        @ApiResponse(responseCode = "404", description = "The voltage level has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> generateVoltageLevelDiagramAndMetadata(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("voltageLevelId") String voltageLevelId,
            @RequestBody Map<String, Object> sldRequestInfos) {
        String result = studyService.generateVoltageLevelSvgAndMetadata(
                voltageLevelId,
                nodeUuid,
                rootNetworkUuid,
                sldRequestInfos);
        return result != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result) :
            ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/buses-or-busbar-sections")
    @Operation(summary = "get the buses for a given network and a given voltage level")
    @ApiResponse(responseCode = "200", description = "The buses list of the network for given voltage level")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<IdentifiableInfos>> getVoltageLevelBusesOrBusbarSections(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("voltageLevelId") String voltageLevelId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getVoltageLevelBusesOrBusbarSections(nodeUuid, rootNetworkUuid, voltageLevelId,
                inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/switches")
    @Operation(summary = "get the switches for a given network and a given voltage level")
    @ApiResponse(responseCode = "200", description = "The switches list of the network for given voltage level")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getVoltageLevelSwitches(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("voltageLevelId") String voltageLevelId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getVoltageLevelTopologyInfos(nodeUuid, rootNetworkUuid, voltageLevelId, inUpstreamBuiltParentNode,
                "switches"));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/bus-bar-sections")
    @Operation(summary = "get bus bar sections information for a given network and voltage level")
    @ApiResponse(responseCode = "200", description = "Bus bar sections information of the given voltage level retrieved")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getVoltageLevelBusBarSections(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("voltageLevelId") String voltageLevelId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getVoltageLevelTopologyInfos(nodeUuid, rootNetworkUuid, voltageLevelId, inUpstreamBuiltParentNode,
                "bus-bar-sections"));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/feeder-bays")
    @Operation(summary = "get feeder bays informations for a given network and voltage level")
    @ApiResponse(responseCode = "200", description = "Feeder bays informations of the given voltage level retrieved")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getVoltageLevelFeederBays(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("voltageLevelId") String voltageLevelId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getVoltageLevelTopologyInfos(nodeUuid, rootNetworkUuid, voltageLevelId, inUpstreamBuiltParentNode,
                "feeder-bays"));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/voltage-levels/{voltageLevelId}/substation-id")
    @Operation(summary = "get the substation ID for a given network and a given voltage level")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The substation Id for a voltageLevel")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getVoltageLevelSubstationId(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "voltageLevelId") @PathVariable("voltageLevelId") String voltageLevelId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        return ResponseEntity.ok().body(studyService.getVoltageLevelSubstationId(studyUuid, nodeUuid, rootNetworkUuid, voltageLevelId, inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/hvdc-lines/{hvdcId}/shunt-compensators")
    @Operation(summary = "For a given hvdc line, get its related Shunt compensators in case of LCC converter station")
    @ApiResponse(responseCode = "200", description = "Hvdc line type and its shunt compensators on each side")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getHvdcLineShuntCompensators(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("hvdcId") String hvdcId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        String hvdcInfos = studyService.getHvdcLineShuntCompensators(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode, hvdcId);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(hvdcInfos);
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/geo-data/lines", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get Network lines graphics")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of line graphics with the given ids, all otherwise")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getLineGraphics(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @RequestBody(required = false) List<String> linesIds) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getLinesGraphics(rootNetworkService.getNetworkUuid(rootNetworkUuid), nodeUuid, rootNetworkUuid, linesIds));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/geo-data/substations", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get Network substations graphics")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of substation graphics with the given ids, all otherwise")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getSubstationGraphics(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @RequestBody(required = false) List<String> substationsIds) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getSubstationsGraphics(rootNetworkService.getNetworkUuid(rootNetworkUuid), nodeUuid, rootNetworkUuid,
                substationsIds));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/equipments-ids")
    @Operation(summary = "Get equipment ids ")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of equipment ids")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkElementsIds(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @RequestBody(required = false) List<String> substationsIds,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode,
            @Parameter(description = "equipment type") @RequestParam(name = "equipmentType") String equipmentType,
            @Parameter(description = "Nominal Voltages") @RequestParam(name = "nominalVoltages", required = false) List<Double> nominalVoltages) {

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkElementsIds(nodeUuid, rootNetworkUuid, substationsIds, inUpstreamBuiltParentNode, equipmentType,
                nominalVoltages));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/elements")
    @Operation(summary = "Get network elements infos")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of network elements infos")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkElementsInfos(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @RequestBody(required = false) List<String> substationsIds,
            @Parameter(description = "Info type") @RequestParam(name = "infoType") String infoType,
            @Parameter(description = "element type") @RequestParam(name = "elementType") String elementType,
            @Parameter(description = "Should get in upstream built node ?")
            @RequestParam(value = "inUpstreamBuiltParentNode", required = false, defaultValue = "false") boolean inUpstreamBuiltParentNode,
            @Parameter(description = "Nominal Voltages") @RequestParam(name = "nominalVoltages", required = false) List<Double> nominalVoltages) {

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkElementsInfos(studyUuid, nodeUuid, rootNetworkUuid, substationsIds, infoType, elementType,
                inUpstreamBuiltParentNode, nominalVoltages));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/elements-from-filters")
    @Operation(summary = "Get network elements infos by evaluating a list of filters")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The list of network elements infos matching the filters"),
        @ApiResponse(responseCode = "404", description = "The study/root network/node is not found")
    })
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkElementsInfosFromFilters(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "The equipment type to filter and return") @RequestParam(name = "equipmentType") @NonNull EquipmentType equipmentType,
            @Parameter(description = "Info type (e.g., LIST, TAB, MAP, FORM)") @RequestParam(name = "infoType", defaultValue = "LIST") String infoType,
            @RequestBody @NonNull List<UUID> filterUuids) {
        studyService.assertIsRootNetworkAndNodeInStudy(studyUuid, rootNetworkUuid, nodeUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(studyService.getNetworkElementsInfosFromFilters(studyUuid, nodeUuid, rootNetworkUuid, equipmentType, infoType, filterUuids));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/elements/{elementId}")
    @Operation(summary = "Get network elements infos")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of network elements infos")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkElementInfos(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "Element id") @PathVariable("elementId") String elementId,
            @Parameter(description = "Element type") @RequestParam(name = "elementType") String elementType,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode,
            @Parameter(description = "Info type parameters") InfoTypeParameters infoTypeParameters) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkElementInfos(studyUuid, nodeUuid, rootNetworkUuid, elementType, infoTypeParameters, elementId,
                inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/countries")
    @Operation(summary = "Get network countries")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of countries")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkCountries(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkCountries(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/nominal-voltages")
    @Operation(summary = "Get network nominal voltages")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of nominal voltages")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkNominalVoltages(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkNominalVoltages(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/branch-or-3wt/{equipmentId}/voltage-level-id")
    @Operation(summary = "Get Voltage level ID for a specific line or 2WT or 3WT and a given side")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The voltage level id attached to line or 2WT or 3WT"), @ApiResponse(responseCode = "204",
            description = "No voltageLevel ID found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getBranchOr3WTVoltageLevelId(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("equipmentId") String equipmentId,
            @RequestParam(value = "side") ThreeSides side,
            @RequestParam(value = "inUpstreamBuiltParentNode", required = false, defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        String voltageLevelId = studyService.getBranchOr3WTVoltageLevelId(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode, equipmentId, side);
        return StringUtils.isEmpty(voltageLevelId) ? ResponseEntity.noContent().build() : ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(voltageLevelId);
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/voltage-levels/{voltageLevelId}/equipments")
    @Operation(summary = "Get voltage level equipments")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Voltage level equipments")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getVoltageLevelEquipments(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "voltage level id") @PathVariable("voltageLevelId") String voltageLevelId,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode) {

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getVoltageLevelEquipments(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode, voltageLevelId));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-map/all")
    @Operation(summary = "Get Network equipments description")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of equipments data")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getAllMapData(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "Substations id") @RequestParam(name = "substationId", required = false) List<String> substationsIds) {

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getAllMapData(studyUuid, nodeUuid, rootNetworkUuid, substationsIds));
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/move")
    @Operation(summary = "Move modifications within or between containers, possibly from another node of the same study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The modifications have been moved")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> moveModifications(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("nodeUuid") UUID targetNodeUuid,
            @Parameter(description = "Node the modifications come from, defaults to the target node") @RequestParam(value = "originNodeUuid", required = false) UUID originNodeUuid,
            @RequestBody List<ModificationMoveInfos> modificationMoveInfos) {
        UUID sourceNodeUuid = Objects.requireNonNullElse(originNodeUuid, targetNodeUuid);
        studyService.assertIsStudyAndNodeExist(studyUuid, targetNodeUuid);
        studyService.assertIsNodeExist(studyUuid, sourceNodeUuid, new StudyException(MOVE_NETWORK_MODIFICATION_FORBIDDEN));
        studyService.assertIsNodeNotReadOnly(targetNodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationActivityRunnerService.runWith(studyUuid, targetNodeUuid, sourceNodeUuid, userId,
            () -> {
                boolean isTargetInDifferentNodeTree = networkModificationService.invalidateNodeTreeWhenMoveModifications(studyUuid, targetNodeUuid, sourceNodeUuid);
                networkModificationService.moveNetworkModifications(studyUuid, sourceNodeUuid, targetNodeUuid, modificationMoveInfos, isTargetInDifferentNodeTree, userId);
            });
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/modification-reference/{referenceModificationUuid}/notification")
    @Operation(summary = "Notifies a study node that this reference modification has been modified")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The reference notification has been transmitted and handled")})
    public ResponseEntity<Void> referenceNotification(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("referenceModificationUuid") UUID referenceModificationUuid, // ?? MAY NOT BE NECESSARY HERE, SHOULD BE KEPT NLY IF IT IS TRANSMITTED TO NETMOD-SERVER
            @Parameter(description = "type of notification") @RequestParam(value = "referenceModificationType") ReferenceNotificationType referenceModificationType,
            @RequestHeader(HEADER_USER_ID) String userId) {
        studyService.assertCanUpdateNodeInStudy(studyUuid, nodeUuid);
        studyService.assertNoBlockedNodeInStudy(studyUuid, nodeUuid);
        // TODO GRD-5063: handle those notifications :
        // will notify all the users who are editing this study ?
        // rebuild the node ? Or let it unbuilt and notify the user ?
        // ATTENTION : this notification to the user is probably useless if the notification sender is the same user
        // if this is a DELETE NOTIFICATION there may be additional things to do but netmod-server will handle the deletions
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "For a list of network modifications passed in body, copy or cut, then append them to target node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The modification list has been updated.")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> copyModifications(@PathVariable("studyUuid") UUID studyUuid,
                                                         @PathVariable("nodeUuid") UUID nodeUuid,
                                                         @RequestBody List<ModificationCopyInfos> modificationInfos) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        List<UUID> modificationsToCopyUuidList = modificationInfos.stream().map(ModificationCopyInfos::modificationUuid).toList();
        handleDuplicateNetworkModifications(studyUuid, nodeUuid, modificationsToCopyUuidList, userId);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/composite-modification", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "For a list of network modifications passed in body, assemble them into a new composite modification")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The composite modification has been created.")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<UUID> assembleModificationsIntoNewComposite(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @RequestBody List<UUID> modificationsUuids) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        UUID newCompositeUuid = networkModificationActivityRunnerService.runWith(studyUuid, nodeUuid, userId,
            () -> {
                networkModificationService.invalidateNodeTreeWhenMoveModification(studyUuid, nodeUuid);
                return networkModificationService.assembleModificationsIntoComposite(studyUuid, nodeUuid, modificationsUuids, userId);
            });
        return ResponseEntity.ok().body(newCompositeUuid);
    }

    @PostMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{modificationUuid}/share")
    @Operation(summary = "Move a composite modification of the node into a directory, replacing it by a reference to it")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The composite modification has been shared.")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> shareCompositeModification(@PathVariable("studyUuid") UUID studyUuid,
                                                           @PathVariable("nodeUuid") UUID nodeUuid,
                                                           @PathVariable("modificationUuid") UUID modificationUuid,
                                                           @RequestParam("name") String name,
                                                           @RequestParam(value = "description", required = false) String description,
                                                           @RequestParam("parentDirectoryUuid") UUID parentDirectoryUuid) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.shareCompositeNetworkModification(studyUuid, nodeUuid, modificationUuid, name, description, parentDirectoryUuid, userId);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/composite-modifications", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "For a list of composite network modifications passed in body, insert them into the target node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The composite modification list has been inserted.")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> insertCompositeModifications(@PathVariable("studyUuid") UUID studyUuid,
                                                         @PathVariable("nodeUuid") UUID nodeUuid,
                                                         @RequestParam("action") CompositeModificationsActionType action,
                                                         @RequestBody List<CompositeInfos> compositeInfos) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        handleInsertCompositeNetworkModifications(studyUuid, nodeUuid, compositeInfos, userId, action);
        return ResponseEntity.ok().build();
    }

    private void handleInsertCompositeNetworkModifications(
            UUID targetStudyUuid,
            UUID targetNodeUuid,
            List<CompositeInfos> compositeInfos,
            String userId,
            CompositeModificationsActionType action) {
        nodeActivityRunnerService.runWith(EDIT_MODIFICATIONS, targetStudyUuid, List.of(targetNodeUuid),
            () -> studyService.insertCompositeNetworkModifications(targetStudyUuid, targetNodeUuid, compositeInfos, userId, action));
    }

    private void handleDuplicateNetworkModifications(UUID targetStudyUuid, UUID targetNodeUuid, List<UUID> modificationsToCopyUuidList, String userId) {
        nodeActivityRunnerService.runWith(EDIT_MODIFICATIONS, targetStudyUuid, List.of(targetNodeUuid),
            () -> studyService.duplicateNetworkModifications(targetStudyUuid, targetNodeUuid, modificationsToCopyUuidList, userId));
    }

    @GetMapping(value = "/export-network-formats")
    @Operation(summary = "get the available export format")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The available export format")})
    @PreAuthorize("true")
    public ResponseEntity<String> getExportFormats() {
        String formatsJson = networkConversionService.getExportFormats();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(formatsJson);
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}")
    @Operation(summary = "export the study's network in the given format")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network in the given format")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<UUID> exportNetwork(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("format") String format,
            @RequestParam(name = "compression", required = false, defaultValue = "ZIP") CompressionType compression,
            @RequestParam(value = "formatParameters", required = false) String parametersJson,
            @RequestParam(value = "fileName") String fileName,
            @RequestParam(value = "exportToGridExplore", required = false, defaultValue = "false") boolean exportToGridExplore,
            @RequestParam(value = "parentDirectoryUuid", required = false) String parentDirectoryUuidStr,
            @RequestParam(value = "description", required = false) String description) {
        if (exportToGridExplore) {
            studyService.assertCanCreateCase(studyUuid, nodeUuid, rootNetworkUuid);
        }
        studyService.assertRootNodeOrBuiltNode(studyUuid, nodeUuid, rootNetworkUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        UUID parentDirectoryUuid = parentDirectoryUuidStr != null ? UUID.fromString(parentDirectoryUuidStr) : null;
        UUID exportUuid = studyService.exportNetwork(studyUuid,
                                                        nodeUuid,
                                                        rootNetworkUuid,
                                                        new NodeExportInfos(exportToGridExplore, parentDirectoryUuid, fileName, description),
                                                        format,
                                                        compression,
                                                        userId,
                                                        parametersJson);
        return ResponseEntity.ok().body(exportUuid);
    }

    @GetMapping(value = "/download-file/{exportUuid}")
    @Operation(summary = "Download exported network file")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The file is downloaded"),
        @ApiResponse(responseCode = "409", description = "Export not ready yet")
    })
    @PreAuthorize("true")
    public ResponseEntity<Resource> downloadExportedNetworkFile(
            @PathVariable("exportUuid") UUID exportUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        ExportNetworkStatus status = networkModificationTreeService.getExportNetworkStatus(exportUuid);
        if (status == ExportNetworkStatus.RUNNING) {
            return ResponseEntity.status(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON).body(null);
        }
        return networkConversionService.downloadExportedNetworkFile(exportUuid, userId);
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/contingency-count")
    @Operation(summary = "Get contingency count for a list of contingency list on a study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The contingency count")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<ContingencyCount> getContingencyCount(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                @Parameter(description = "Contingency list UUIDs") @RequestParam(name = "contingencyListIds",
                                                                        required = false) List<UUID> contingencyListIds) {
        return ResponseEntity.ok().body(CollectionUtils.isEmpty(contingencyListIds) ? ActionsService.EMPTY_CONTINGENCY_COUNT : studyService.getContingencyCount(studyUuid, contingencyListIds, nodeUuid,
                rootNetworkUuid));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/limit-violations")
    @Operation(summary = "Get limit violations.")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The limit violations")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<LimitViolationInfos>> getLimitViolations(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                       @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                       @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                       @Parameter(description = "JSON array of filters") @RequestParam(name = "filters", required = false) String filters,
                                                       @Parameter(description = "JSON array of global filters") @RequestParam(name = "globalFilters", required = false) String globalFilters,
                                                       Sort sort) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getLimitViolations(nodeUuid, rootNetworkUuid, filters, globalFilters, sort));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/computation/result/enum-values")
    @Operation(summary = "Get Enum values")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The Enum values")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<String>> getResultEnumValues(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                    @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                    @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                    @Parameter(description = "Computing Type") @RequestParam(name = "computingType") ComputationType computingType,
                                                                    @Parameter(description = "Enum name") @RequestParam(name = "enumName") String enumName) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getResultEnumValues(nodeUuid, rootNetworkUuid, computingType, enumName));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/substations/{substationId}/svg")
    @Operation(summary = "get the substation diagram for the given network and substation")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The svg"),
        @ApiResponse(responseCode = "404", description = "The substation has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<byte[]> generateSubstationDiagram(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("substationId") String substationId,
            @RequestBody Map<String, Object> sldRequestInfos) {
        byte[] result = studyService.generateSubstationSvg(substationId, nodeUuid, rootNetworkUuid, sldRequestInfos);
        return result != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(result) :
                ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network/substations/{substationId}/svg-and-metadata")
    @Operation(summary = "get the substation diagram for the given network and substation")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The svg and metadata"),
        @ApiResponse(responseCode = "404", description = "The substation has not been found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> generateSubstationDiagramAndMetadata(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @PathVariable("substationId") String substationId,
            @RequestBody Map<String, Object> sldRequestInfos) {
        String result = studyService.generateSubstationSvgAndMetadata(substationId, nodeUuid, rootNetworkUuid, sldRequestInfos);
        return result != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result) :
            ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-area-diagram", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "get the network area diagram for the given network and voltage levels")
    @ApiResponse(responseCode = "200", description = "The svg")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> generateNetworkAreaDiagram(
            @PathVariable("studyUuid") UUID studyUuid,
            @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @PathVariable("nodeUuid") UUID nodeUuid,
            @RequestBody Map<String, Object> nadRequestInfos) {
        String result = studyService.generateNetworkAreaDiagram(nodeUuid, rootNetworkUuid, nadRequestInfos);
        return result != null ? ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result) :
            ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/parent-nodes-report", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get node report with its parent nodes")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The node report"), @ApiResponse(responseCode = "404", description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<Report>> getParentNodesReport(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                                    @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                    @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                    @Parameter(description = "Node only report") @RequestParam(value = "nodeOnlyReport", required = false,
                                                                            defaultValue = "true") boolean nodeOnlyReport,
                                                                    @Parameter(description = "The report Type") @RequestParam(name = "reportType") StudyService.ReportType reportType,
                                                                    @Parameter(description = "Severity levels") @RequestParam(name = "severityLevels", required = false) Set<String> severityLevels) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getParentNodesReport(nodeUuid, rootNetworkUuid, nodeOnlyReport, reportType, severityLevels));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the report logs of the given node and all its parents")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The report logs of the node and all its parent"), @ApiResponse(responseCode = "404",
            description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<ReportPage> getReportLogs(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                                    @Parameter(description = "root network id") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                    @Parameter(description = "node id") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                    @Parameter(description = "report id") @RequestParam(name = "reportId", required = false) UUID reportId,
                                                                    @Parameter(description = "The message filter") @RequestParam(name = "message", required = false) String messageFilter,
                                                                    @Parameter(description = "Severity levels filter") @RequestParam(name = "severityLevels",
                                                                            required = false) Set<String> severityLevels,
                                                                    @Parameter(description = "If we wanted the paged version of the results or not") @RequestParam(name = "paged", required = false,
                                                                            defaultValue = "false") boolean paged,
                                                                    Pageable pageable) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        rootNetworkService.assertIsRootNetworkInStudy(studyUuid, rootNetworkUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getReportLogs(nodeUuid, rootNetworkUuid, reportId, messageFilter, severityLevels, paged, pageable));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get search term matches in parent nodes filtered logs")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The search term matches in the parent nodes filtered logs"),
        @ApiResponse(responseCode = "404", description = "The study/node is not found")
    })
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getSearchTermMatchesInFilteredLogs(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "root network id") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "node id") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "report id") @RequestParam(name = "reportId", required = false) UUID reportId,
            @Parameter(description = "The message filter") @RequestParam(name = "message", required = false) String messageFilter,
            @Parameter(description = "Severity levels filter") @RequestParam(name = "severityLevels", required = false) Set<String> severityLevels,
            @Parameter(description = "The search term") @RequestParam(name = "searchTerm") String searchTerm,
            @Parameter(description = "Rows per page") @RequestParam(name = "pageSize") int pageSize
    ) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        rootNetworkService.assertIsRootNetworkInStudy(studyUuid, rootNetworkUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(
                studyService.getSearchTermMatchesInFilteredLogs(nodeUuid, rootNetworkUuid, reportId, severityLevels, messageFilter, searchTerm, pageSize));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/aggregated-severities", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the report severities of the given node and all its parents")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The report severities of the node and all its parent"), @ApiResponse(responseCode = "404",
            description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Set<String>> getParentNodesAggregatedReportSeverities(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                                       @Parameter(description = "root network id") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                       @Parameter(description = "node id") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                       @Parameter(description = "reportId") @RequestParam(name = "reportId", required = false) UUID reportId) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        rootNetworkService.assertIsRootNetworkInStudy(studyUuid, rootNetworkUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getAggregatedReportSeverities(nodeUuid, rootNetworkUuid, reportId));
    }

    @GetMapping(value = "/svg-component-libraries")
    @Operation(summary = "Get a list of the available svg component libraries")
    @ApiResponse(responseCode = "200", description = "The list of the available svg component libraries")
    @PreAuthorize("true")
    public ResponseEntity<List<String>> getAvailableSvgComponentLibraries() {
        List<String> libraries = singleLineDiagramService.getAvailableSvgComponentLibraries();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(libraries);
    }

    @GetMapping(value = "/studies/{studyUuid}/network-modifications/references/write-access")
    @Operation(summary = "Whether the study contains shared modifications, including nested in its composites, and, if so, whether the user can write on all, some or none of them")
    @ApiResponse(responseCode = "200", description = "The write access on the shared modifications was returned")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<SharedModificationsWriteAccess> getSharedModificationsWriteAccess(@PathVariable("studyUuid") UUID studyUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return ResponseEntity.ok().body(studyService.getSharedModificationsWriteAccess(studyUuid, userId));
    }

    @GetMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications", produces = MediaType.TEXT_PLAIN_VALUE)
    @Operation(summary = "Get network modifications from a node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network modifications was returned"), @ApiResponse(responseCode = "404", description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkModifications(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                                               @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                                               @RequestParam(name = "onlyStashed", required = false, defaultValue = "false") Boolean onlyStashed,
                                                                                               @Parameter(description = "Only metadata") @RequestParam(name = "onlyMetadata", required = false,
                                                                                                       defaultValue = "false") Boolean onlyMetadata) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(networkModificationTreeService.getNetworkModifications(nodeUuid, onlyStashed, onlyMetadata, userId));
    }

    @GetMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/export", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get network modifications to export for a given node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network modifications to export was returned"), @ApiResponse(responseCode = "404",
            description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getExportedNetworkModifications(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                          @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getExportedNetworkModifications(studyUuid, nodeUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications")
    @Operation(summary = "Create a network modification for a node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network modification was created"), @ApiResponse(responseCode = "404", description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> createNetworkModification(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                          @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                          @RequestBody String modificationAttributes) {
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationActivityRunnerService.runWith(studyUuid, nodeUuid, userId,
            () -> {
                networkModificationTreeService.invalidateNodeTreeWithLF(studyUuid, nodeUuid, InvalidateNodeTreeParameters.ComputationsInvalidationMode.ALL);
                networkModificationService.createNetworkModification(studyUuid, nodeUuid, modificationAttributes, userId);
            });
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{uuid}")
    @Operation(summary = "Update a modification in the study network")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network modification was updated"), @ApiResponse(responseCode = "404", description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateNetworkModification(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                          @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                          @Parameter(description = "Network modification UUID") @PathVariable("uuid") UUID networkModificationUuid,
                                                          @RequestBody String modificationAttributes) {
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationActivityRunnerService.runWith(studyUuid, nodeUuid, userId,
            () -> networkModificationService.updateNetworkModification(studyUuid, modificationAttributes, nodeUuid, networkModificationUuid, userId));
        return ResponseEntity.ok().build();
    }

    @DeleteMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications")
    @Operation(summary = "Delete network modifications for a node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network modifications was deleted"), @ApiResponse(responseCode = "404", description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> deleteNetworkModifications(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                           @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                           @Parameter(description = "Network modification UUIDs") @RequestParam(name = "uuids") List<UUID> networkModificationUuids) {
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.deleteNetworkModifications(studyUuid, nodeUuid, networkModificationUuids, userId);

        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications", params = "stashed")
    @Operation(summary = "Stash or restore network modifications for a node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network modifications were stashed / restored "), @ApiResponse(responseCode = "404",
            description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> stashNetworkModifications(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                               @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                               @Parameter(description = "Network modification UUIDs") @RequestParam("uuids") List<UUID> networkModificationUuids,
                                                               @Parameter(description = "Stashed Modification") @RequestParam(name = "stashed", required = true) Boolean stashed) {
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationActivityRunnerService.runWith(studyUuid, nodeUuid, userId,
            () -> {
                if (stashed.booleanValue()) {
                    networkModificationService.stashNetworkModifications(studyUuid, nodeUuid, networkModificationUuids, userId);
                } else {
                    networkModificationService.restoreNetworkModifications(studyUuid, nodeUuid, networkModificationUuids, userId);
                }
            });
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/activation", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Activates or deactivates network modifications of a node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The activation of the network modifications has been updated"), @ApiResponse(responseCode = "404",
            description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateNetworkModificationsActivation(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                     @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                     @Parameter(description = "Network modification UUIDs") @RequestBody List<UUID> networkModificationUuids,
                                                                     @Parameter(description = "Activate or deactivate the modifications") @RequestParam("active") boolean active) {
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationActivityRunnerService.runWith(studyUuid, nodeUuid, userId,
            () -> {
                networkModificationService.updateNetworkModificationsActivation(studyUuid, nodeUuid, networkModificationUuids, userId, active);
            });
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{modificationUuid}/name-and-description")
    @Operation(summary = "Updates the name and the description of a network modification")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Update the name and the description of a network modification"),
        @ApiResponse(responseCode = "404", description = "The study/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateModificationNameAndDescription(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                     @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                     @PathVariable UUID modificationUuid,
                                                                     @RequestBody String metadata) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationService.updateNetworkModificationNameAndDescription(studyUuid, nodeUuid, modificationUuid, metadata, userId);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-modifications/root-network-applicability", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Update the applicability of network modifications for a node on a specific root network")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Update the applicability of network modifications on a node in a specific root network"),
        @ApiResponse(responseCode = "404", description = "The study/root network/node is not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateNetworkModificationsApplicability(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                     @Parameter(description = "Root network UUID") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                     @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid,
                                                                     @Parameter(description = "Network modification UUIDs") @RequestBody Set<UUID> networkModificationUuids,
                                                                     @Parameter(description = "New applicability value") @RequestParam(name = "applicable") Boolean applicable) {
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationActivityRunnerService.runWith(studyUuid, nodeUuid, userId,
            () -> {
                networkModificationService.updateNetworkModificationsApplicabilityInRootNetwork(studyUuid, nodeUuid, rootNetworkUuid, networkModificationUuids, userId, applicable);
            });
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/search", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search studies in elasticsearch")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of studies found")})
    @PreAuthorize("true")
    public ResponseEntity<List<CreatedStudyBasicInfos>> searchStudies(@Parameter(description = "Lucene query") @RequestParam(value = "q") String query) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.searchStudies(query));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/search", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search equipments in elasticsearch")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "List of equipments found"),
        @ApiResponse(responseCode = "404", description = "The study not found"),
        @ApiResponse(responseCode = "400", description = "The fieLd selector is unknown")
    })
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<EquipmentInfos>> searchEquipments(
        @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
        @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
        @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
        @Parameter(description = "User input") @RequestParam(value = "userInput") String userInput,
        @Parameter(description = "What against to match") @RequestParam(value = "fieldSelector") EquipmentInfosService.FieldSelector fieldSelector,
        @Parameter(description = "Should search in upstream built node") @RequestParam(value = "inUpstreamBuiltParentNode", required = false, defaultValue = "false") boolean inUpstreamBuiltParentNode,
        @Parameter(description = "Equipment type") @RequestParam(value = "equipmentType", required = false) String equipmentType) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
            .body(studyService.searchEquipments(nodeUuid, rootNetworkUuid, userInput, fieldSelector, equipmentType, inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/modifications/indexation-infos", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Search modifications in elasticsearch by equipment")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "List of modifications found"),
        @ApiResponse(responseCode = "404", description = "The study not found"),
    })
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<ModificationsSearchResultByNode>> searchModifications(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "User input") @RequestParam(value = "userInput") String userInput) {
        studyService.assertIsStudyExist(studyUuid);
        rootNetworkService.assertIsRootNetworkInStudy(studyUuid, rootNetworkUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(studyService.searchModifications(rootNetworkUuid, userInput));
    }

    private void buildNewNode(UUID studyUuid, UUID referenceId, NetworkModificationNode createdNode, String userId) {
        studyService.getRootNetworksToBuildNewNode(studyUuid, referenceId, createdNode).forEach(rootNetworkUuid ->
            nodeActivityRunnerService.runWith(BUILD, studyUuid, rootNetworkUuid, List.of(createdNode.getId()),
                () -> networkModificationService.buildNode(studyUuid, createdNode.getId(), rootNetworkUuid, userId)));
    }

    @GetMapping(value = "/nodes/infos", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the name and the study of each given node")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Infos of the found nodes, unknown nodes are omitted"),
    })
    @PreAuthorize("true")
    public ResponseEntity<List<NodeInfos>> getNodesInfos(
            @Parameter(description = "Node UUIDs") @RequestParam("ids") List<UUID> nodeUuids) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(networkModificationTreeService.getNodesInfos(nodeUuids));
    }

    @PostMapping(value = "/studies/root-network-tags", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the root network tags of the given studies")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Root network tags by study, unknown studies are ignored"),
    })
    @PreAuthorize("@authorizationService.canRead(#studyUuids)")
    public ResponseEntity<Map<UUID, List<String>>> getRootNetworkTags(
            @Parameter(description = "Study UUIDs") @RequestBody List<UUID> studyUuids) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .body(rootNetworkService.getRootNetworkTags(studyUuids));
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/nodes/{id}")
    @Operation(summary = "Create a node as before / after the given node ID")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node has been added"),
        @ApiResponse(responseCode = "404", description = "The study or the node not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<NetworkModificationNode> createNode(@RequestBody NetworkModificationNode node,
                                                         @Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                         @Parameter(description = "parent id of the node created") @PathVariable(name = "id") UUID referenceId,
                                                         @Parameter(description = "node is inserted before the given node ID") @RequestParam(name = "mode", required = false,
                                                                 defaultValue = "CHILD") InsertMode insertMode) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        NetworkModificationNode newNode = nodeActivityRunnerService.runWith(EDIT_TREE, studyUuid, insertMode.isChild() ? List.of() : List.of(referenceId),
            () -> studyService.createNode(studyUuid, referenceId, node, insertMode, userId));
        buildNewNode(studyUuid, referenceId, newNode, userId);

        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(newNode);
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/nodes/{id}", params = {"sequenceType"})
    @Operation(summary = "Create a node sequence after the given node ID")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node sequence has been added"),
        @ApiResponse(responseCode = "404", description = "The study or the node not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<NetworkModificationNode> createSequence(
                                                              @Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                              @Parameter(description = "parent id of the node created") @PathVariable(name = "id") UUID referenceId,
                                                              @Parameter(description = "sequence to create") @RequestParam("sequenceType") NodeSequenceType nodeSequenceType) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        // a sequence is added as a child at every level, so it reparents nothing and holds nothing
        NetworkModificationNode sequenceParentNode = studyService.createSequence(studyUuid, referenceId, nodeSequenceType, userId);
        buildNewNode(studyUuid, referenceId, sequenceParentNode, userId);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(sequenceParentNode);
    }

    @DeleteMapping(value = "/studies/{studyUuid}/tree/nodes")
    @Operation(summary = "Delete node with given ids")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Nodes have been successfully deleted"),
        @ApiResponse(responseCode = "404", description = "The study or the nodes not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> deleteNodes(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                           @Parameter(description = "ids of children to remove") @RequestParam("ids") List<UUID> nodeIds,
                                           @Parameter(description = "deleteChildren") @RequestParam(value = "deleteChildren", defaultValue = "false") boolean deleteChildren) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        nodeActivityRunnerService.runWith(DELETE_NODES, studyUuid, nodeIds,
            () -> studyService.deleteNodes(studyUuid, nodeIds, deleteChildren, userId, true));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/nodes/{id}/stash")
    @Operation(summary = "Move to trash the node with given id")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node has been successfully moved to trash"),
        @ApiResponse(responseCode = "403", description = "The node can't be moved to trash"),
        @ApiResponse(responseCode = "404", description = "The study or the node not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> stashNode(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                 @Parameter(description = "id of child to delete (move to trash)") @PathVariable("id") UUID nodeId,
                                                 @Parameter(description = "to stash a node with its children") @RequestParam(value = "stashChildren", defaultValue = "false") boolean stashChildren) {
        studyService.assertIsNodeNotReadOnly(nodeId);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        nodeActivityRunnerService.runWith(DELETE_NODES, studyUuid, List.of(nodeId),
            () -> studyService.stashNode(studyUuid, nodeId, stashChildren, userId));
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/tree/nodes/stash")
    @Operation(summary = "Get the list of nodes in the trash for a given study")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The list of nodes in the trash")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<Pair<AbstractNode, Integer>>> getStashedNodes(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid) {
        return ResponseEntity.ok().body(studyService.getStashedNodes(studyUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/tree/nodes/restore")
    @Operation(summary = "restore nodes below the given anchor node")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The list of nodes in the trash")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> restoreNodes(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                            @Parameter(description = "ids of nodes to restore") @RequestParam("ids") List<UUID> nodeIds,
                                            @Parameter(description = "id of node below which the node will be restored") @RequestParam("anchorNodeId") UUID anchorNodeId) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        // the restored nodes land under the anchor, so it is held exactly as an insertion under it would be
        nodeActivityRunnerService.runWith(EDIT_TREE, studyUuid, List.of(anchorNodeId),
            () -> studyService.restoreNodes(studyUuid, nodeIds, anchorNodeId, userId));
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/tree")
    @Operation(summary = "Get network modification tree for the given study")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "network modification tree"),
        @ApiResponse(responseCode = "404", description = "The study or the node not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<RootNode> getNetworkModificationTree(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                               @Parameter(description = "root network uuid") @RequestParam(value = "rootNetworkUuid", required = false) UUID rootNetworkUuid) {
        RootNode rootNode = networkModificationTreeService.getStudyTreeWithReferencesInfos(studyUuid, rootNetworkUuid);
        return rootNode != null ?
            ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(rootNode)
            : ResponseEntity.notFound().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/tree/node-activities")
    @Operation(summary = "Get the activities running in a study")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "The running activities, empty when the study is idle"))
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<NodeActivityInfos>> getNodeActivities(
            @Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(nodeActivityService.getActivities(studyUuid));
    }

    @GetMapping(value = "/studies/{studyUuid}/subtree")
    @Operation(summary = "Get network modification subtree for the given study")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "network modification subtree"),
        @ApiResponse(responseCode = "404", description = "The study or the parent node not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<NetworkModificationNode> getNetworkModificationSubtree(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                                 @Parameter(description = "parent node uuid") @RequestParam(value = "parentNodeUuid") UUID parentNodeUuid,
                                                                 @Parameter(description = "root network uuid") @RequestParam(value = "rootNetworkUuid", required = false) UUID rootNetworkUuid) {
        NetworkModificationNode parentNode = (NetworkModificationNode) networkModificationTreeService.getStudySubtreeWithReferencesInfos(studyUuid, parentNodeUuid, rootNetworkUuid);
        return parentNode != null ?
                ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(parentNode)
                : ResponseEntity.notFound().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/tree/nodes")
    @Operation(summary = "update node")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node has been updated"),
        @ApiResponse(responseCode = "404", description = "The study or the node not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateNode(@RequestBody NetworkModificationNode node,
                                                 @Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationTreeService.updateNode(studyUuid, node, userId);
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/tree/nodes/{parentUuid}/children-column-positions")
    @Operation(summary = "update children column positions")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The node column positions have been updated"),
        @ApiResponse(responseCode = "404", description = "The study or a node was not found")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateNodesColumnPositions(@RequestBody List<NetworkModificationNode> children,
                                                 @Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                 @Parameter(description = "parent node uuid") @PathVariable("parentUuid") UUID parentUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        networkModificationTreeService.updateNodesColumnPositions(studyUuid, parentUuid, children, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/tree/nodes/{id}")
    @Operation(summary = "get simplified node")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "simplified nodes (without children"),
        @ApiResponse(responseCode = "404", description = "The study or the node not found")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<AbstractNode> getNode(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                @Parameter(description = "node uuid") @PathVariable("id") UUID nodeId,
                                                @Parameter(description = "root network uuid") @RequestParam(value = "rootNetworkUuid", required = false) UUID rootNetworkUuid) {
        AbstractNode node = networkModificationTreeService.getNodeWithReferencesInfos(nodeId, rootNetworkUuid);
        return node != null ?
                ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(node)
                : ResponseEntity.notFound().build();
    }

    @RequestMapping(value = "/studies/{studyUuid}/nodes", method = RequestMethod.HEAD)
    @Operation(summary = "Test if a node name exists")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "node name exists"),
        @ApiResponse(responseCode = "204", description = "node name doesn't exist"),
    })
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Void> nodeNameExists(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                               @Parameter(description = "Node name") @RequestParam("nodeName") String nodeName) {

        return networkModificationTreeService.isNodeNameExists(studyUuid, nodeName) ? ResponseEntity.ok().build() : ResponseEntity.noContent().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/nodes/nextUniqueName")
    @Operation(summary = "Get unique node name")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "unique node name generated")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getUniqueNodeName(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid) {

        return ResponseEntity.ok().body(networkModificationTreeService.getUniqueNodeName(studyUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/build")
    @Operation(summary = "build a study node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The study node has been built"),
                           @ApiResponse(responseCode = "404", description = "The study or node doesn't exist"),
                           @ApiResponse(responseCode = "403", description = "The study node can't be built")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> buildNode(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                          @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                          @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        if (networkModificationService.isNodeBuilt(nodeUuid, rootNetworkUuid)) {
            return ResponseEntity.ok().build();
        }
        nodeActivityRunnerService.runWith(BUILD, studyUuid, rootNetworkUuid, List.of(nodeUuid),
            () -> networkModificationService.buildNode(studyUuid, nodeUuid, rootNetworkUuid, userId));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/unbuild")
    @Operation(summary = "unbuild a study node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The study node has been unbuilt"),
        @ApiResponse(responseCode = "404", description = "The study or node doesn't exist"),
        @ApiResponse(responseCode = "403", description = "The study node is not a model node")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> unbuildNode(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                          @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                          @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        // unbuildStudyNode only reaches the children of a security node whose loadflow has run
        NodeActivityType unbuildType = networkModificationTreeService.isSecurityNodeWithLoadFlowDone(nodeUuid, rootNetworkUuid)
            ? UNBUILD_CHILDREN : UNBUILD;
        nodeActivityRunnerService.runWith(unbuildType, studyUuid, rootNetworkUuid, List.of(nodeUuid),
            () -> studyService.unbuildStudyNode(studyUuid, nodeUuid, rootNetworkUuid, userId));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/nodes/unbuild-all")
    @Operation(summary = "unbuild all study nodes in all root networks")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "All study nodes has been unbuilt in all root networks"),
        @ApiResponse(responseCode = "404", description = "The study or node doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> unbuildAllNodes(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        UUID rootNodeUuid = networkModificationTreeService.getStudyRootNodeUuid(studyUuid);
        nodeActivityRunnerService.runWith(UNBUILD_ALL, studyUuid, List.of(rootNodeUuid),
            () -> studyService.unbuildNodeTree(studyUuid, rootNodeUuid, userId));
        return ResponseEntity.ok().build();
    }

    @PutMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/build/stop")
    @Operation(summary = "stop a node build")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The build has been stopped"),
                           @ApiResponse(responseCode = "404", description = "The study or node doesn't exist")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> stopBuild(@Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                                      @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                      @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid) {
        studyService.stopBuild(nodeUuid, rootNetworkUuid);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/reindex-all")
    @Operation(summary = "reindex root network")
    @ApiResponse(responseCode = "200", description = "Root network reindexed")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> reindexRootNetwork(@Parameter(description = "study uuid") @PathVariable("studyUuid") UUID studyUuid,
                                             @Parameter(description = "root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid) {
        studyService.reindexRootNetwork(studyUuid, rootNetworkUuid);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/studies/{studyUuid}/notification")
    @Operation(summary = "Create study related notification")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The notification has been sent"),
    })
    @PreAuthorize("true")
    public ResponseEntity<Void> notify(@PathVariable("studyUuid") UUID studyUuid) {
        studyService.notify(studyUuid);
        return ResponseEntity.ok().build();
    }

    // --- Dynamic Mapping Endpoints BEGIN --- //

    @GetMapping(value = "/studies/{studyUuid}/dynamic-mapping/network/values")
    @Operation(summary = "Fetch attribute values of the first root network of a study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of attribute values of the first root network")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkValuesFromStudy(@PathVariable("studyUuid") UUID studyUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkValuesFromStudy(studyUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/dynamic-mapping/network/matches/rule")
    @Operation(summary = "Get the equipment ids that matches the given rule.")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Equipment ids that matches the given rule")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkMatchesFromStudy(@PathVariable("studyUuid") UUID studyUuid, @RequestBody String ruleToMatch) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getNetworkMatchesFromStudy(studyUuid, ruleToMatch));
    }

    // --- Dynamic Mapping Endpoints END --- //

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-modifications/voltage-init", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get the voltage init modifications from a node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The voltage init modifications was returned"), @ApiResponse(responseCode = "404",
            description = "The study/node is not found, or has no voltage init result")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getVoltageInitModifications(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                              @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                              @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getVoltageInitModifications(nodeUuid, rootNetworkUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-modifications/voltage-init")
    @Operation(summary = "Clone the voltage init modifications, then append them to node")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The voltage init modifications have been appended.")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> insertVoltageInitModifications(@PathVariable("studyUuid") UUID studyUuid,
                                                               @Parameter(description = "rootNetworkUuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                               @PathVariable("nodeUuid") UUID nodeUuid) {
        studyService.assertIsStudyAndNodeExist(studyUuid, nodeUuid);
        studyService.assertIsNodeNotReadOnly(nodeUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        nodeActivityRunnerService.runWith(EDIT_MODIFICATIONS, studyUuid, List.of(nodeUuid),
            () -> studyService.insertVoltageInitModifications(studyUuid, nodeUuid, rootNetworkUuid, userId));
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/network-visualizations/parameters")
    @Operation(summary = "Get network visualization parameters on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network visualization parameters")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> getNetworkVisualizationParametersValues(
            @PathVariable("studyUuid") UUID studyUuid) {
        return ResponseEntity.ok().body(studyService.getNetworkVisualizationParametersValues(studyUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/network-visualizations/parameters")
    @Operation(summary = "set network visualization parameters on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The network visualization parameters are set")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> setNetworkVisualizationParametersValues(
            @PathVariable("studyUuid") UUID studyUuid,
            @RequestBody(required = false) String networkVisualizationParametersValues) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.setNetworkVisualizationParametersValues(studyUuid, networkVisualizationParametersValues, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/optional-services")
    @Operation(summary = "Get all the optional services and their status")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "List of optional services")})
    @PreAuthorize("true")
    public ResponseEntity<List<ServiceStatusInfos>> getOptionalServices() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(remoteServicesInspector.getOptionalServices());
    }

    static class MyEnumConverter<E extends Enum<E>> extends PropertyEditorSupport {
        private final Class<E> enumClass;

        MyEnumConverter(Class<E> enumClass) {
            this.enumClass = enumClass;
        }

        @Override
        public void setAsText(final String text) throws IllegalArgumentException {
            try {
                E value = Enum.valueOf(enumClass, text.toUpperCase());
                setValue(value);
            } catch (IllegalArgumentException _) {
                String avail = StringUtils.join(enumClass.getEnumConstants(), ", ");
                throw new IllegalArgumentException(String.format("Enum unknown entry '%s' should be among %s", text, avail));
            }
        }
    }

    static class MyModificationTypeConverter extends PropertyEditorSupport {

        MyModificationTypeConverter() {
            super();
        }

        @Override
        public void setAsText(final String text) throws IllegalArgumentException {
            setValue(ModificationType.getTypeFromUri(text));
        }
    }

    @GetMapping(value = "/servers/infos")
    @Operation(summary = "Get the information of all backend servers (if not filter with view parameter)")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The information on all known servers"),
        @ApiResponse(responseCode = "207", description = "Partial result because some servers haven't responded or threw an error"),
        @ApiResponse(responseCode = "424", description = "All requests have failed, no information retrieved")})
    @PreAuthorize("true")
    public ResponseEntity<Map<String, JsonNode>> getSuiteServersInformation(
            @Parameter(description = "The view which will be used to filter the returned services") @RequestParam final Optional<FrontService> view
    ) { //Map<String, Info> from springboot-actuator
        try {
            return ResponseEntity.ok(remoteServicesInspector.getServicesInfo(view.orElse(null)));
        } catch (final PartialResultException e) {
            return ResponseEntity.status(HttpStatus.MULTI_STATUS).body((Map<String, JsonNode>) e.getResult());
        }
    }

    @GetMapping(value = "/servers/about")
    @Operation(summary = "Get the aggregated about information from all (if not filter with view parameter) backend servers")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "The information on all known servers"),
        @ApiResponse(responseCode = "207", description = "Partial result because some servers haven't responded or threw an error"),
        @ApiResponse(responseCode = "424", description = "All requests have failed, no information retrieved")})
    @PreAuthorize("true")
    public ResponseEntity<AboutInfo[]> getSuiteAboutInformation(
            @Parameter(description = "The view which will be used to filter the returned services") @RequestParam final Optional<FrontService> view
    ) {
        final ResponseEntity<Map<String, JsonNode>> suiteServersInfo = this.getSuiteServersInformation(view);
        return ResponseEntity.status(suiteServersInfo.getStatusCode()).body(
                remoteServicesInspector.convertServicesInfoToAboutInfo(Objects.requireNonNullElseGet(suiteServersInfo.getBody(), Map::of)));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/filters/evaluate")
    @Operation(summary = "Evaluate a filter to get matched elements")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of matched elements")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> evaluateFilter(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                    defaultValue = "false") boolean inUpstreamBuiltParentNode,
            @RequestBody String filter) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.evaluateFilter(nodeUuid, rootNetworkUuid, inUpstreamBuiltParentNode, filter));
    }

    @PostMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/global-filter/evaluate",
        produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Evaluate a global filter to get matched elements")
    @ApiResponse(responseCode = "200", description = "The list of matched elements")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<String>> evaluateGlobalFilter(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Node uuid") @PathVariable("nodeUuid") UUID nodeUuid,
            @Parameter(description = "The equipments types to filter and return") @RequestParam(name = "equipmentTypes") @NonNull final List<EquipmentType> equipmentTypes,
            @RequestBody @NonNull GlobalFilter filter) {
        this.studyService.assertIsRootNetworkAndNodeInStudy(studyUuid, rootNetworkUuid, nodeUuid);
        return ResponseEntity.ok(studyService.evaluateGlobalFilter(nodeUuid, rootNetworkUuid, equipmentTypes, filter));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/filters/{filterUuid}/elements")
    @Operation(summary = "Evaluate a filter on root node to get matched elements")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of matched elements")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> exportFilter(
            @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
            @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
            @Parameter(description = "Filter uuid to be applied") @PathVariable("filterUuid") UUID filterUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.exportFilter(rootNetworkUuid, filterUuid));
    }

    // temporary - used by grid-explore only to prevent filter conversion from dysfunctioning since it does not have access to root networks yet
    @GetMapping(value = "/studies/{studyUuid}/filters/{filterUuid}/elements")
    @Operation(summary = "Evaluate a filter on root node and first root network of study to get matched elements")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of matched elements")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> exportFilterFromFirstRootNetwork(
        @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
        @Parameter(description = "Filter uuid to be applied") @PathVariable("filterUuid") UUID filterUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.exportFilterFromFirstRootNetwork(studyUuid, filterUuid));
    }

    // temporary - used by grid-explore only to prevent filter conversion from dysfunctioning since it does not have access to root networks yet
    @PostMapping(value = "/studies/{studyUuid}/filters/elements")
    @Operation(summary = "Evaluate filters list on first root network of study to get matched identifiables elements")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of matched identifiables elements")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> evaluateFiltersOnFirstRootNetwork(
        @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
        // the body should match FiltersWithEquipmentTypes in filter-server
        @Parameter(description = "Filters to evaluate") @RequestBody String filters) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.evaluateFiltersFromFirstRootNetwork(studyUuid, filters));
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/filters/elements")
    @Operation(summary = "Evaluate a list of filters on root node to get matched elements")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The list of matched elements")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<String> exportFilters(
        @Parameter(description = "Study uuid") @PathVariable("studyUuid") UUID studyUuid,
        @Parameter(description = "Root network uuid") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
        @Parameter(description = "nodeUuid") @PathVariable("nodeUuid") UUID nodeUuid,
        @Parameter(description = "Filters uuid to be resolved") @RequestParam("filtersUuid") List<UUID> filtersUuid,
        @Parameter(description = "Should get in upstream built node ?") @RequestParam(value = "inUpstreamBuiltParentNode", required = false,
                defaultValue = "false") boolean inUpstreamBuiltParentNode) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.exportFilters(rootNetworkUuid, filtersUuid, nodeUuid, inUpstreamBuiltParentNode));
    }

    @GetMapping(value = "/studies/{studyUuid}/node-aliases")
    @Operation(summary = "Get node aliases attached to a given study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "The study's attached aliases")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<List<NodeAlias>> getNodeAliases(
        @PathVariable("studyUuid") UUID studyUuid) {
        studyService.assertIsStudyExist(studyUuid);
        return ResponseEntity.ok().body(studyService.getNodeAliases(studyUuid));
    }

    @PostMapping(value = "/studies/{studyUuid}/node-aliases")
    @Operation(summary = "Update node aliases attached to a given study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "Node aliases have been updated"), @ApiResponse(responseCode = "404", description = "Study doesn't exists")})
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> setNodeAliases(
        @PathVariable("studyUuid") UUID studyUuid,
        @RequestBody List<NodeAlias> nodeAliases) {
        studyService.assertIsStudyExist(studyUuid);
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyService.updateNodeAliases(studyUuid, nodeAliases, userId);
        return ResponseEntity.ok().build();
    }

    @GetMapping(value = "/studies/{studyUuid}/spreadsheet/parameters", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get global parameters of the spreadsheets")
    @ApiResponse(responseCode = "200", description = "Get the parameters")
    @ApiResponse(responseCode = "204", description = "The study does not exist")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<SpreadsheetParameters> getSpreadsheetParameters(@PathVariable("studyUuid") final UUID studyUuid) {
        return ResponseEntity.of(this.studyService.getSpreadsheetParameters(studyUuid));
    }

    @PutMapping(value = "/studies/{studyUuid}/spreadsheet/parameters", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Update global parameters of the spreadsheets")
    @ApiResponse(responseCode = "204", description = "The parameters are updated")
    @ApiResponse(responseCode = "404", description = "The study does not exist")
    @PreAuthorize("@authorizationService.canWrite(#studyUuid)")
    public ResponseEntity<Void> updateSpreadsheetParameters(@PathVariable("studyUuid") final UUID studyUuid,
                                                            @RequestBody final SpreadsheetParameters spreadsheetParameters) {
        return (this.studyService.updateSpreadsheetParameters(studyUuid, spreadsheetParameters) ? ResponseEntity.noContent() : ResponseEntity.notFound()).build();
    }

    @GetMapping(value = "/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/computations/status")
    @Operation(summary = "Get all computation status on study")
    @ApiResponses(value = {@ApiResponse(responseCode = "200", description = "all status are returned")})
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Map<ComputationType, String>> getAllComputationsStatus(@Parameter(description = "Study UUID") @PathVariable("studyUuid") UUID studyUuid,
                                                                                 @Parameter(description = "Root network UUID") @PathVariable("rootNetworkUuid") UUID rootNetworkUuid,
                                                                                 @Parameter(description = "Node UUID") @PathVariable("nodeUuid") UUID nodeUuid) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(studyService.getAllComputationsStatus(studyUuid, rootNetworkUuid, nodeUuid));
    }

    @GetMapping(value = "/studies/{studyUuid}/export/{studyName}", produces = "application/zip")
    @Operation(summary = "Export a study as a zip archive")
    @ApiResponse(responseCode = "200", description = "The study archive as zip")
    @ApiResponse(responseCode = "404", description = "Study or root network not found")
    @PreAuthorize("@authorizationService.canRead(#studyUuid)")
    public ResponseEntity<Resource> exportStudy(@PathVariable("studyUuid") UUID studyUuid,
                                                @PathVariable("studyName") String studyName) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        ContentDisposition contentDisposition = ContentDisposition.attachment().filename(studyName + ".zip").build();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(contentDisposition);
        headers.setContentType(MediaType.parseMediaType("application/zip"));
        return ResponseEntity.ok().headers(headers).body(studyExportService.exportStudy(studyUuid, userId));
    }

    @PostMapping(value = "/studies/import")
    @Operation(summary = "Create a study and its root networks from a previously exported study archive")
    @ApiResponse(responseCode = "200", description = "Study imported successfully")
    @PreAuthorize("@authorizationService.canRead(#treeExportInfos.studyUuid)")
    public ResponseEntity<Void> importStudy(@RequestBody TreeExportInfos treeExportInfos) {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        studyImportService.importStudy(treeExportInfos, userId);
        return ResponseEntity.ok().build();
    }
}
