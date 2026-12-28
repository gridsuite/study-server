/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.rootnetworks;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.powsybl.network.store.client.NetworkStoreService;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.study.server.ContextConfigurationWithTestChannel;
import org.gridsuite.study.server.dto.*;
import org.gridsuite.study.server.dto.networkexport.PermissionType;
import org.gridsuite.study.server.elasticsearch.EquipmentInfosService;
import org.gridsuite.study.server.networkmodificationtree.dto.BuildStatus;
import org.gridsuite.study.server.networkmodificationtree.dto.InsertMode;
import org.gridsuite.study.server.networkmodificationtree.dto.NetworkModificationNode;
import org.gridsuite.study.server.networkmodificationtree.dto.NodeBuildStatus;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeEntity;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.service.*;
import org.gridsuite.study.server.service.directory.DirectoryService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.gridsuite.study.server.utils.TestUtils;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.gridsuite.study.server.notification.NotificationService.HEADER_USER_ID;
import static org.gridsuite.study.server.utils.TestUtils.createModificationNodeInfo;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@SpringBootTest
@DisableElasticsearch
@ContextConfigurationWithTestChannel
@Import(AllowAllAuthTestConfiguration.class)
@WithMockUser(username = "userId")
class RootNetworkApplicabilityTest {
    private static final String APPLICABILITY_URL = "/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/network-modifications/root-network-applicability";

    private static final String USER_ID = "userId";

    private static final UUID NETWORK_UUID = UUID.randomUUID();
    private static final UUID CASE_UUID = UUID.randomUUID();
    private static final String CASE_NAME = "caseName";
    private static final String CASE_FORMAT = "caseFormat";
    private static final UUID REPORT_UUID = UUID.randomUUID();

    private static final String NODE_1_NAME = "node1";
    private static final String NODE_2_NAME = "node2";

    // tag of the root network created by TestUtils.createDummyStudy
    private static final String ROOT_NETWORK_TAG_1 = "dum";
    private static final String ROOT_NETWORK_TAG_2 = "sec";

    private static final UUID MODIFICATION_1 = UUID.randomUUID();

    @Autowired
    private StudyRepository studyRepository;
    @Autowired
    private NetworkModificationTreeService networkModificationTreeService;
    @Autowired
    private StudyRootNetworkService studyRootNetworkService;
    @Autowired
    private StudyRootNetworkService rootNetworkStudyService;
    @Autowired
    private NetworkModificationService networkModificationService;
    @Autowired
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;
    @Autowired
    private RootNetworkService rootNetworkService;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OutputDestination output;

    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;
    @MockitoBean
    private DirectoryService directoryService;
    @MockitoBean
    private CaseService caseService;
    @MockitoBean
    private NetworkService networkService;
    @MockitoBean
    private ReportService reportService;
    @MockitoBean
    private EquipmentInfosService equipmentInfosService;
    @MockitoBean
    private NetworkStoreService networkStoreService;
    @MockitoBean
    private UserAdminService userAdminService;

    @Test
    void testUpdateApplicability() throws Exception {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyRepository.save(studyEntity);
        List<BasicRootNetworkInfos> rootNetworkBasicInfos = rootNetworkStudyService.getExistingBasicRootNetworkInfos(studyEntity.getId());
        UUID rootNetworkUuid = rootNetworkBasicInfos.getFirst().rootNetworkUuid();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);

        // an unknown modification returns 404 and does not update anything
        UUID invalidModificationUuid = UUID.randomUUID();
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND)).when(networkModificationRestService).verifyModifications(firstNode.getModificationGroupUuid(), Set.of(invalidModificationUuid));
        mockMvc.perform(put(APPLICABILITY_URL, studyEntity.getId(), rootNetworkUuid, firstNode.getId())
                .content(objectMapper.writeValueAsString(List.of(invalidModificationUuid)))
                .contentType(MediaType.APPLICATION_JSON)
                .param("applicable", Boolean.FALSE.toString()))
            .andExpect(status().isNotFound());
        verify(networkModificationRestService, never()).updateRootNetworkApplicability(anyList(), anyString(), anyBoolean(), eq("userId"));

        doNothing().when(networkModificationRestService).verifyModifications(firstNode.getModificationGroupUuid(), Set.of(MODIFICATION_1));

        // deactivating the modification on that root network is forwarded with its tag
        mockMvc.perform(put(APPLICABILITY_URL, studyEntity.getId(), rootNetworkUuid, firstNode.getId())
                .content(objectMapper.writeValueAsString(List.of(MODIFICATION_1)))
                .contentType(MediaType.APPLICATION_JSON)
                .param("applicable", Boolean.FALSE.toString()))
            .andExpect(status().isOk());
        verify(networkModificationRestService, times(1))
                .updateRootNetworkApplicability(List.of(MODIFICATION_1), ROOT_NETWORK_TAG_1, false, "userId");

        // and so is activating it back
        mockMvc.perform(put(APPLICABILITY_URL, studyEntity.getId(), rootNetworkUuid, firstNode.getId())
                .content(objectMapper.writeValueAsString(List.of(MODIFICATION_1)))
                .contentType(MediaType.APPLICATION_JSON)
                .param("applicable", Boolean.TRUE.toString()))
            .andExpect(status().isOk());
        verify(networkModificationRestService, times(1))
                .updateRootNetworkApplicability(List.of(MODIFICATION_1), ROOT_NETWORK_TAG_1, true, "userId");
    }

    @Test
    void testUpdateApplicabilityOfSharedModificationNeedsWritePermission() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyRepository.save(studyEntity);
        UUID rootNetworkUuid = rootNetworkStudyService.getExistingBasicRootNetworkInfos(studyEntity.getId()).getFirst().rootNetworkUuid();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);

        // the modification is a reference to a shared modification the user is not allowed to write on
        UUID sharedModificationUuid = UUID.randomUUID();
        doReturn(List.of(new ModificationReference(MODIFICATION_1, sharedModificationUuid, null))).when(networkModificationRestService).getModificationReferences(List.of(MODIFICATION_1));
        doThrow(HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", null, null, null))
            .when(directoryService).checkPermission(List.of(sharedModificationUuid), null, USER_ID, PermissionType.WRITE, false);

        UUID studyUuid = studyEntity.getId();
        UUID nodeUuid = firstNode.getId();
        Set<UUID> modificationUuids = Set.of(MODIFICATION_1);
        assertThrows(HttpClientErrorException.class, () -> networkModificationService.updateNetworkModificationsApplicabilityInRootNetwork(
            studyUuid, nodeUuid, rootNetworkUuid, modificationUuids, USER_ID, false));

        // the applicability of the shared modification is left untouched
        verify(networkModificationRestService, never()).updateRootNetworkApplicability(anyList(), anyString(), anyBoolean(), eq("userId"));
    }

    @Test
    void testBuildInfosCarryRootNetworkTag() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyEntity.setMonoRoot(false);
        studyRepository.save(studyEntity);
        UUID rootNetworkUuid = rootNetworkStudyService.getExistingBasicRootNetworkInfos(studyEntity.getId()).getFirst().rootNetworkUuid();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);
        NetworkModificationNode secondNode = networkModificationTreeService.createNode(studyEntity, firstNode.getId(), createModificationNodeInfo(NODE_2_NAME), InsertMode.AFTER, null);

        // the network modification server resolves the applicability of each modification from that tag
        networkModificationTreeService.buildNode(studyEntity.getId(), secondNode.getId(), rootNetworkUuid, "userId", null);

        ArgumentCaptor<BuildInfos> buildInfosCaptor = ArgumentCaptor.captor();
        verify(networkModificationRestService).buildNode(any(UUID.class), any(UUID.class), buildInfosCaptor.capture(), isNull());
        assertEquals(ROOT_NETWORK_TAG_1, buildInfosCaptor.getValue().getRootNetworkTag());
    }

    @Test
    void testApplicationContextCarriesRootNetworkTag() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyEntity.setMonoRoot(false);
        studyRepository.save(studyEntity);
        RootNetworkEntity rootNetworkEntity = studyEntity.getRootNetworks().getFirst();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);

        assertEquals(ROOT_NETWORK_TAG_1, rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkEntity.getId(), firstNode.getId(), NETWORK_UUID).rootNetworkTag());
    }

    @Test
    void testMonoRootStudyBuildCarriesNoRootNetworkTag() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyEntity.setMonoRoot(true);
        studyRepository.save(studyEntity);
        RootNetworkEntity rootNetworkEntity = studyEntity.getRootNetworks().getFirst();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);

        networkModificationTreeService.buildNode(studyEntity.getId(), firstNode.getId(), rootNetworkEntity.getId(), USER_ID, null);

        ArgumentCaptor<BuildInfos> buildInfosCaptor = ArgumentCaptor.captor();
        verify(networkModificationRestService).buildNode(any(UUID.class), any(UUID.class), buildInfosCaptor.capture(), isNull());
        assertNull(buildInfosCaptor.getValue().getRootNetworkTag());
        // whereas the modifications written are associated with the real tag, for the study to turn multi root network later
        assertEquals(rootNetworkEntity.getTag(),
                rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkEntity.getId(), firstNode.getId(), NETWORK_UUID).rootNetworkTag());
    }

    @Test
    void testTurningMultiRootNetworkInvalidatesWhatWasBuiltBefore() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyEntity.setMonoRoot(true);
        studyRepository.save(studyEntity);
        UUID rootNetworkUuid = studyEntity.getRootNetworks().getFirst().getId();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);
        networkModificationTreeService.updateNodeBuildStatus(firstNode.getId(), rootNetworkUuid, NodeBuildStatus.from(BuildStatus.BUILT));
        assertTrue(networkModificationTreeService.getNodeBuildStatus(firstNode.getId(), rootNetworkUuid).isBuilt());

        RootNetworkInfos secondRootNetworkInfos = RootNetworkInfos.builder()
            .id(UUID.randomUUID())
            .name("secondRootNetworkName")
            .caseInfos(new CaseInfos(UUID.randomUUID(), UUID.randomUUID(), CASE_NAME, CASE_FORMAT))
            .networkInfos(new NetworkInfos(UUID.randomUUID(), UUID.randomUUID().toString()))
            .reportUuid(UUID.randomUUID())
            .tag(ROOT_NETWORK_TAG_2)
            .build();
        rootNetworkService.insertCreationRequest(studyEntity.getId(), secondRootNetworkInfos, USER_ID);
        studyRootNetworkService.createRootNetwork(studyEntity.getId(), secondRootNetworkInfos);

        // the node was built while the applicabilities were ignored, it has to be built again now they are not
        assertFalse(studyRepository.findById(studyEntity.getId()).orElseThrow().isMonoRoot());
        assertFalse(networkModificationTreeService.getNodeBuildStatus(firstNode.getId(), rootNetworkUuid).isBuilt());
    }

    @Test
    void testRenamingARootNetworkTagCarriesTheApplicabilitiesAlong() throws Exception {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyRepository.save(studyEntity);
        UUID rootNetworkUuid = rootNetworkStudyService.getExistingBasicRootNetworkInfos(studyEntity.getId()).getFirst().rootNetworkUuid();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);
        NetworkModificationNode secondNode = networkModificationTreeService.createNode(studyEntity, firstNode.getId(), createModificationNodeInfo(NODE_2_NAME), InsertMode.AFTER, null);

        // an applicability is keyed by the tag, so renaming it must reach every modification group of the study
        updateRootNetwork(studyEntity.getId(), rootNetworkUuid, ROOT_NETWORK_TAG_2);

        ArgumentCaptor<List<UUID>> groupUuidsCaptor = ArgumentCaptor.captor();
        verify(networkModificationRestService, times(1)).renameRootNetworkTag(groupUuidsCaptor.capture(), eq(ROOT_NETWORK_TAG_1), eq(ROOT_NETWORK_TAG_2), eq(USER_ID));
        assertEquals(Set.of(firstNode.getModificationGroupUuid(), secondNode.getModificationGroupUuid()), Set.copyOf(groupUuidsCaptor.getValue()));

        // an update carrying no tag at all leaves it as it was, so it is not a rename
        updateRootNetwork(studyEntity.getId(), rootNetworkUuid, null);
        verify(networkModificationRestService, times(1)).renameRootNetworkTag(any(), any(), any(), any());

        // and neither is an update carrying the tag the root network already has
        updateRootNetwork(studyEntity.getId(), rootNetworkUuid, ROOT_NETWORK_TAG_2);
        verify(networkModificationRestService, times(1)).renameRootNetworkTag(any(), any(), any(), any());
    }

    @Test
    void testRenamingARootNetworkTagNeedsTheSharedModificationsTheUserCannotWriteOnToBeAssociatedWithIt() throws Exception {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyRepository.save(studyEntity);
        UUID rootNetworkUuid = rootNetworkStudyService.getExistingBasicRootNetworkInfos(studyEntity.getId()).getFirst().rootNetworkUuid();

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);

        // the study points to a shared modification the user is not allowed to write on, and not associated with the new tag
        doThrow(HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", null, null, null))
            .when(networkModificationRestService).assertRootNetworkTagsAllowed(List.of(firstNode.getModificationGroupUuid()), List.of(), List.of(), List.of(ROOT_NETWORK_TAG_2),
                USER_ID);

        UUID studyUuid = studyEntity.getId();
        RootNetworkInfos renamingTagInfos = RootNetworkInfos.builder().id(rootNetworkUuid).tag(ROOT_NETWORK_TAG_2).build();
        assertThrows(HttpClientErrorException.class, () -> rootNetworkStudyService.updateRootNetworkRequest(studyUuid, renamingTagInfos, USER_ID));

        // neither the tag nor the applicabilities are touched
        assertEquals(ROOT_NETWORK_TAG_1, rootNetworkService.getRootNetworkTag(rootNetworkUuid));
        verify(networkModificationRestService, never()).renameRootNetworkTag(any(), any(), any(), any());

        // an update keeping the tag is no rename, so it needs no permission
        updateRootNetwork(studyUuid, rootNetworkUuid, ROOT_NETWORK_TAG_1);
        verify(networkModificationRestService, times(1)).assertRootNetworkTagsAllowed(any(), any(), any(), any(), any());
    }

    @Test
    void testGetSharedModificationsWriteAccess() throws Exception {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyRepository.save(studyEntity);
        UUID studyUuid = studyEntity.getId();

        // a study with no modification node contains no shared modification, and the server is not even asked
        assertEquals(SharedModificationsWriteAccess.NO_SHARED_MODIFICATION, getSharedModificationsWriteAccess(studyUuid));
        verify(networkModificationRestService, never()).getReferencedModificationsWriteAccess(any(), any());

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);
        doReturn(SharedModificationsWriteAccess.NONE_WRITABLE).when(networkModificationRestService)
            .getReferencedModificationsWriteAccess(List.of(firstNode.getModificationGroupUuid()), USER_ID);

        assertEquals(SharedModificationsWriteAccess.NONE_WRITABLE, getSharedModificationsWriteAccess(studyUuid));
    }

    private SharedModificationsWriteAccess getSharedModificationsWriteAccess(UUID studyUuid) throws Exception {
        return objectMapper.readValue(mockMvc.perform(get("/v1/studies/{studyUuid}/network-modifications/references/write-access", studyUuid))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), SharedModificationsWriteAccess.class);
    }

    @Test
    void testGetRootNetworkTagsNamingRestrictions() throws Exception {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        studyRepository.save(studyEntity);
        UUID studyUuid = studyEntity.getId();

        // a study with no modification node contains no shared modification, and the server is not even asked
        assertEquals(RestrictionsOnTags.UNRESTRICTED, getRootNetworkTagsNamingRestrictions(studyUuid));
        verify(networkModificationRestService, never()).getRootNetworkTagsNamingRestrictions(any(), any(), any());

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);
        List<UUID> groupUuids = List.of(firstNode.getModificationGroupUuid());

        // the tags already used in the study are sent to be left out, as in the error values of a refused creation or rename
        List<String> studyTags = rootNetworkService.getStudyRootNetworkTags(studyUuid);
        doReturn(RestrictionsOnTags.UNRESTRICTED).when(networkModificationRestService).getRootNetworkTagsNamingRestrictions(groupUuids, studyTags, USER_ID);
        assertEquals(RestrictionsOnTags.UNRESTRICTED, getRootNetworkTagsNamingRestrictions(studyUuid));

        doReturn(new RestrictionsOnTags(true, List.of("A", "B"))).when(networkModificationRestService)
            .getRootNetworkTagsNamingRestrictions(groupUuids, studyTags, USER_ID);
        assertEquals(new RestrictionsOnTags(true, List.of("A", "B")), getRootNetworkTagsNamingRestrictions(studyUuid));
    }

    private RestrictionsOnTags getRootNetworkTagsNamingRestrictions(UUID studyUuid) throws Exception {
        return objectMapper.readValue(mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/tags-naming-restrictions", studyUuid)
                .header(HEADER_USER_ID, USER_ID))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), RestrictionsOnTags.class);
    }

    @Test
    void testDeletingARootNetworkDropsTheApplicabilitiesOfItsTag() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, CASE_NAME, CASE_FORMAT, REPORT_UUID);
        UUID deletedRootNetworkUuid = UUID.randomUUID();
        studyEntity.addRootNetwork(RootNetworkInfos.builder()
            .id(deletedRootNetworkUuid)
            .name("secondRootNetworkName")
            .caseInfos(new CaseInfos(UUID.randomUUID(), UUID.randomUUID(), CASE_NAME, CASE_FORMAT))
            .networkInfos(new NetworkInfos(UUID.randomUUID(), UUID.randomUUID().toString()))
            .reportUuid(UUID.randomUUID())
            .tag(ROOT_NETWORK_TAG_2)
            .build().toEntity(objectMapper));
        studyRepository.save(studyEntity);

        NodeEntity rootNode = networkModificationTreeService.createRoot(studyEntity);
        NetworkModificationNode firstNode = networkModificationTreeService.createNode(studyEntity, rootNode.getIdNode(), createModificationNodeInfo(NODE_1_NAME), InsertMode.AFTER, null);

        rootNetworkStudyService.deleteRootNetworks(studyEntity.getId(), List.of(deletedRootNetworkUuid), USER_ID);

        verify(networkModificationRestService, times(1)).deleteRootNetworkTags(List.of(firstNode.getModificationGroupUuid()), List.of(ROOT_NETWORK_TAG_2));
    }

    private void updateRootNetwork(UUID studyUuid, UUID rootNetworkUuid, String tag) throws Exception {
        mockMvc.perform(put("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}", studyUuid, rootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(RootNetworkInfos.builder().id(rootNetworkUuid).tag(tag).build())))
            .andExpect(status().isOk());
    }

    @AfterEach
    void tearDown() {
        studyRepository.findAll().forEach(s -> networkModificationTreeService.doDeleteTree(s.getId()));
        studyRepository.deleteAll();
        output.clear();
        // the database is shared by the test classes: leave no study tree behind
        studyRepository.findAll().forEach(s -> networkModificationTreeService.doDeleteTree(s.getId()));
        studyRepository.deleteAll();
    }
}
