/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.studycontroller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.gridsuite.study.server.dto.NodeInfos;
import org.gridsuite.study.server.dto.ReportLog;
import org.gridsuite.study.server.dto.ReportPage;
import org.gridsuite.study.server.dto.RootNetworkNodeInfo;
import org.gridsuite.study.server.dto.modification.ModificationApplicationContext;
import org.gridsuite.study.server.dto.modification.ModificationType;
import org.gridsuite.study.server.dto.modification.NetworkModificationsResult;
import org.gridsuite.study.server.networkmodificationtree.dto.*;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeEntity;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.utils.MatcherReportLog;
import org.gridsuite.study.server.utils.TestUtils;
import org.gridsuite.study.server.utils.wiremock.ReportLogSearchWireMockVerifier;
import org.gridsuite.study.server.utils.wiremock.WireMockStubs;
import org.gridsuite.study.server.utils.wiremock.WireMockUtilsCriteria;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.util.Pair;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.test.web.servlet.MvcResult;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.gridsuite.study.server.utils.JsonUtils.getModificationContextJsonString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Florent MILLOT {@literal <florent.millot_externe at rte-france.com>}
 */
class StudyNodeControllerTest extends StudyTestBase {

    @Test
    void testCutAndPasteNode() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        assertEquals(0, rootNode.getChildren().get(0).getColumnPosition());
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID_2, "node2", userId);
        NetworkModificationNode emptyNode = createNetworkModificationNode(study1Uuid, rootNode.getId(), EMPTY_MODIFICATION_GROUP_UUID, VARIANT_ID_2, "emptyNode", userId);
        assertEquals(0, node1.getColumnPosition());
        assertEquals(1, node2.getColumnPosition());
        assertEquals(1, emptyNode.getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   emptyNode
         *       /  \
         *    node1 node2
         *
         */

        // add modification on node "node1"
        String createTwoWindingsTransformerAttributes = "{\"type\":\"" + ModificationType.TWO_WINDINGS_TRANSFORMER_CREATION
                + "\",\"equipmentId\":\"2wtId\",\"equipmentName\":\"2wtName\",\"seriesResistance\":\"10\",\"seriesReactance\":\"10\",\"magnetizingConductance\":\"100\","
                        + "\"magnetizingSusceptance\":\"100\",\"ratedVoltage1\":\"480\",\"ratedVoltage2\":\"380\",\"voltageLevelId1\":\"CHOO5P6\",\"busOrBusbarSectionId1\":\"CHOO5P6_1\","
                                + "\"voltageLevelId2\":\"CHOO5P6\",\"busOrBusbarSectionId2\":\"CHOO5P6_1\"}";
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node1.getId(), firstRootNetworkUuid)
                .content(createTwoWindingsTransformerAttributes).contentType(MediaType.APPLICATION_JSON)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node1.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node1.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        Pair<String, List<ModificationApplicationContext>> modificationBody = Pair.of(createTwoWindingsTransformerAttributes,
                List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node1.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        // add modification on node "node2"
        String createLoadAttributes = "{\"type\":\"" + ModificationType.LOAD_CREATION
                + "\",\"loadId\":\"loadId1\",\"loadName\":\"loadName1\",\"loadType\":\"UNDEFINED\",\"activePower\":\"100.0\",\"reactivePower\":\"50.0\",\"voltageLevelId\":\"idVL1\","
                        + "\"busId\":\"idBus1\"}";
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node2.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createLoadAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node2.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node2.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        modificationBody = Pair.of(createLoadAttributes, List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node2.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        rootNetworkNodeInfoService.updateRootNetworkNode(node2.getId(), studyTestUtils.getOneRootNetworkUuid(study1Uuid),
            RootNetworkNodeInfo.builder()
                .loadFlowResultUuid(UUID.randomUUID())
                .securityAnalysisResultUuid(UUID.randomUUID())
                .stateEstimationResultUuid(UUID.randomUUID())
                .pccMinResultUuid(UUID.randomUUID())
                .build()
        );

        // node2 should not have any child
        List<NodeEntity> allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        assertEquals(0, allNodes.stream().filter(nodeEntity -> nodeEntity.getParentNode() != null && nodeEntity.getParentNode().getIdNode().equals(node2.getId())).count());

        // cut the node1 and paste it after node2
        cutAndPasteNode(study1Uuid, node1, node2.getId(), InsertMode.AFTER, 0, userId);
        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        Map<UUID, AbstractNode> allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node2.getId()).getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   emptyNode
         *       |
         *     node2
         *       |
         *     node1
         */

        //node2 should now have 1 child : node 1
        assertEquals(List.of(node1.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(node2.getId()))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));

        //modificationNode should now have 1 child : node2
        assertEquals(List.of(node2.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(modificationNodeUuid))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));

        // cut and paste the node2 before emptyNode
        cutAndPasteNode(study1Uuid, node2, emptyNode.getId(), InsertMode.BEFORE, 1, userId);
        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(modificationNodeUuid).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node2.getId()).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(emptyNode.getId()).getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   node2
         *       |              |
         *     node1        emptyNode
         */

        //rootNode should now have 2 children : modificationNode and node2
        assertEquals(List.of(modificationNodeUuid, node2.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(rootNode.getId()))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));

        //node1 parent should be modificiationNode
        assertEquals(List.of(node1.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(modificationNodeUuid))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));

        // emptyNode parent should be node2
        assertEquals(List.of(emptyNode.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(node2.getId()))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));

        //cut and paste node2 in a new branch starting from modificationNode
        cutAndPasteNode(study1Uuid, node2, modificationNodeUuid, InsertMode.CHILD, 1, userId);
        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(modificationNodeUuid).getColumnPosition());
        assertEquals(1, allNodesInfos.get(emptyNode.getId()).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(2, allNodesInfos.get(node2.getId()).getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   emptyNode
         *     /      \
         *  node1    node2
         */

        //modificationNode should now have 2 children : node1 and node2
        assertEquals(List.of(node1.getId(), node2.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(modificationNodeUuid))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));

        // modificationNode should now have 2 children : emptyNode and modificationNode
        assertEquals(List.of(modificationNodeUuid, emptyNode.getId()), allNodes.stream()
            .filter(nodeEntity ->
                nodeEntity.getParentNode() != null
                    && nodeEntity.getParentNode().getIdNode().equals(rootNode.getId()))
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toList()));
    }

    @Test
    void testCutAndPasteNodeAroundItself() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);

        UUID stubGetCountUuid = wireMockStubs.stubNetworkModificationCountGet(node1.getModificationGroupUuid().toString(), 0);

        //try to cut and paste a node before itself and expect forbidden
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                study1Uuid, node1.getId(), node1.getId(), InsertMode.BEFORE)
                )
            .andExpect(status().isForbidden());
        wireMockStubs.verifyNetworkModificationCountsGet(stubGetCountUuid, node1.getModificationGroupUuid().toString());

        //try to cut and paste a node after itself and expect forbidden
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                study1Uuid, node1.getId(), node1.getId(), InsertMode.AFTER)
                )
            .andExpect(status().isForbidden());
        wireMockStubs.verifyNetworkModificationCountsGet(stubGetCountUuid, node1.getModificationGroupUuid().toString());

        //try to cut and paste a node in a new branch after itself and expect forbidden
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                study1Uuid, node1.getId(), node1.getId(), InsertMode.CHILD)
                )
            .andExpect(status().isForbidden());
        wireMockStubs.verifyNetworkModificationCountsGet(stubGetCountUuid, node1.getModificationGroupUuid().toString());
    }

    @Test
    void testCutAndPasteNodeWithoutModification() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID rootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, UUID.randomUUID(), VARIANT_ID, "node1", BuildStatus.BUILT, userId);

        NetworkModificationNode emptyNode = createNetworkModificationNode(study1Uuid, rootNode.getId(), EMPTY_MODIFICATION_GROUP_UUID, VARIANT_ID_2, "emptyNode", BuildStatus.BUILT, userId);
        NetworkModificationNode emptyNodeChild = createNetworkModificationNode(study1Uuid, emptyNode.getId(), UUID.randomUUID(), VARIANT_ID_3, "emptyNodeChild", BuildStatus.BUILT, userId);

        UUID stubDeleteReportsId = wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/reports"))
            .willReturn(WireMock.ok())).getId();

        cutAndPasteNode(study1Uuid, emptyNode, node1.getId(), InsertMode.BEFORE, 1, userId);

        wireMockStubs.verifyDeleteReports(stubDeleteReportsId, 1);

        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(emptyNode.getId(), rootNetworkUuid).getGlobalBuildStatus());
        assertEquals(BuildStatus.BUILT, networkModificationTreeService.getNodeBuildStatus(node1.getId(), rootNetworkUuid).getGlobalBuildStatus());
        assertEquals(BuildStatus.BUILT, networkModificationTreeService.getNodeBuildStatus(emptyNodeChild.getId(), rootNetworkUuid).getGlobalBuildStatus());
    }

    @Test
    void testCutAndPasteNodeWithModification() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID rootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, UUID.randomUUID(), VARIANT_ID, "node1", BuildStatus.BUILT, userId);

        NetworkModificationNode notEmptyNode = createNetworkModificationNode(study1Uuid, rootNode.getId(), UUID.randomUUID(), VARIANT_ID_2, "notEmptyNode", BuildStatus.BUILT, userId);
        NetworkModificationNode notEmptyNodeChild = createNetworkModificationNode(study1Uuid, notEmptyNode.getId(), UUID.randomUUID(), VARIANT_ID_3, "notEmptyNodeChild", BuildStatus.BUILT, userId);

        UUID stubDeleteReportsId = wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/reports"))
            .willReturn(WireMock.ok())).getId();

        cutAndPasteNode(study1Uuid, notEmptyNode, node1.getId(), InsertMode.BEFORE, 1, userId);

        wireMockStubs.verifyDeleteReports(stubDeleteReportsId, 2);

        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(notEmptyNode.getId(), rootNetworkUuid).getGlobalBuildStatus());
        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(node1.getId(), rootNetworkUuid).getGlobalBuildStatus());
        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(notEmptyNodeChild.getId(), rootNetworkUuid).getGlobalBuildStatus());
    }

    @Test
    void testCutAndPastErrors() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs("userId", CASE_UUID);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);

        //try cut non-existing node and expect not found
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                study1Uuid, UUID.randomUUID(), node1.getId(), InsertMode.AFTER)
                )
            .andExpect(status().isNotFound());

        //try to cut to a non-existing position and expect not found
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                study1Uuid, node1.getId(), UUID.randomUUID(), InsertMode.AFTER)
                )
            .andExpect(status().isNotFound());

        //try to cut and paste to before the root node and expect forbidden
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                study1Uuid, node1.getId(), rootNode.getId(), InsertMode.BEFORE)
                )
            .andExpect(status().isForbidden());
    }

    @Test
    void testCutAndPasteSubtree() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID rootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, UUID.randomUUID(), VARIANT_ID, "node1", BuildStatus.BUILT, userId);
        NetworkModificationNode emptyNode = createNetworkModificationNode(study1Uuid, rootNode.getId(), EMPTY_MODIFICATION_GROUP_UUID, VARIANT_ID_2, "emptyNode", BuildStatus.BUILT, userId);
        NetworkModificationNode emptyNodeChild = createNetworkModificationNode(study1Uuid, emptyNode.getId(), UUID.randomUUID(), VARIANT_ID_3, "emptyNodeChild", BuildStatus.BUILT, userId);

        assertEquals(0, rootNode.getChildren().get(0).getColumnPosition());
        assertEquals(1, emptyNode.getColumnPosition());
        assertEquals(0, node1.getColumnPosition());
        assertEquals(0, emptyNodeChild.getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   emptyNode
         *     /                    \
         *  node1              emptyNodeChild
         */

        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/subtrees?subtreeToCutParentNodeUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}",
                study1Uuid, emptyNode.getId(), emptyNodeChild.getId())
                )
            .andExpect(status().isForbidden());

        // cut and paste emptyNode branch in after node 1
        UUID deleteModificationIndexStub = wireMockStubs.stubNetworkModificationDeleteIndex();
        UUID stubDeleteReportsId = wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/reports"))
            .willReturn(WireMock.ok())).getId();
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/subtrees?subtreeToCutParentNodeUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}",
                study1Uuid, emptyNode.getId(), node1.getId())
                )
            .andExpect(status().isOk());
        wireMockStubs.verifyNetworkModificationDeleteIndex(deleteModificationIndexStub);

        Map<UUID, AbstractNode> allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(modificationNodeUuid).getColumnPosition());
        assertEquals(0, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(emptyNode.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(emptyNodeChild.getId()).getColumnPosition());
        /*
         *              rootNode
         *              /
         * modificationNode
         *     /
         *  node1
         *    /
         *  emptyNode
         *    /
         *  emptyNodeChild
         */

        checkNodeBuildStatusUpdatedMessageReceived(study1Uuid, List.of(emptyNode.getId(), emptyNodeChild.getId()));
        checkComputationStatusMessageReceived();

        checkSubtreeMovedMessageSent(study1Uuid, emptyNode.getId(), node1.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);

        wireMockStubs.verifyDeleteReports(stubDeleteReportsId, 1);

        assertEquals(BuildStatus.BUILT, networkModificationTreeService.getNodeBuildStatus(node1.getId(), rootNetworkUuid).getGlobalBuildStatus());
        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(emptyNode.getId(), rootNetworkUuid).getGlobalBuildStatus());
        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(emptyNodeChild.getId(), rootNetworkUuid).getGlobalBuildStatus());

        mockMvc.perform(get(STUDIES_URL +
                "/{studyUuid}/subtree?parentNodeUuid={parentSubtreeNode}",
            study1Uuid, emptyNode.getId())
            ).andExpect(status().isOk());

        mockMvc.perform(get(STUDIES_URL +
                "/{studyUuid}/subtree?parentNodeUuid={parentSubtreeNode}",
            study1Uuid, UUID.randomUUID())
            ).andExpect(status().isNotFound());
    }

    @SuppressWarnings("checkstyle:LambdaBodyLength")
    private void cutAndPasteNode(UUID studyUuid, NetworkModificationNode nodeToCopy, UUID referenceNodeUuid, InsertMode insertMode, int childCount, String userId) throws Exception {
        UUID stubUuid = wireMockStubs.stubNetworkModificationCountGet(nodeToCopy.getModificationGroupUuid().toString(),
            EMPTY_MODIFICATION_GROUP_UUID.equals(nodeToCopy.getModificationGroupUuid()) ? 0 : 1);
        boolean wasBuilt = rootNetworkNodeInfoService.getRootNetworkNodeInfo(nodeToCopy.getId(), studyTestUtils.getOneRootNetworkUuid(studyUuid)).get().getNodeBuildStatus().toDto().isBuilt();
        UUID deleteModificationIndexStub = wireMockStubs.stubNetworkModificationDeleteIndex();
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCutUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                studyUuid, nodeToCopy.getId(), referenceNodeUuid, insertMode)
                )
            .andExpect(status().isOk());
        checkElementUpdatedMessageSent(studyUuid, userId);
        wireMockStubs.verifyNetworkModificationCountsGet(stubUuid, nodeToCopy.getModificationGroupUuid().toString());

        boolean nodeHasModifications = networkModificationTreeService.hasModifications(nodeToCopy.getId(), false);

        wireMockStubs.verifyNetworkModificationCountsGet(stubUuid, nodeToCopy.getModificationGroupUuid().toString());

        /*
         * moving node
         */
        //nodeMoved
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals(studyUuid, message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.NODE_MOVED, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(nodeToCopy.getId(), message.getHeaders().get(NotificationService.HEADER_MOVED_NODE));
        assertEquals(insertMode.name(), message.getHeaders().get(NotificationService.HEADER_INSERT_MODE));

        /*
         * invalidating moving node
         */
        //nodeUpdated
        if (wasBuilt) {
            assertNotNull(TestUtils.receiveStudyUpdate(output, studyUpdateDestination));
        }
        checkComputationStatusMessageReceived();

        if (!nodeHasModifications) {
            return;
        }

        /*
         * invalidating old children
         */
        IntStream.rangeClosed(1, childCount).forEach(i -> {
            //nodeUpdated
            if (wasBuilt) {
                assertNotNull(TestUtils.receiveStudyUpdate(output, studyUpdateDestination));
            }
            checkComputationStatusMessageReceived();
        });

        if (wasBuilt) {
            wireMockStubs.verifyNetworkModificationDeleteIndex(deleteModificationIndexStub, 1 + childCount);
        }
    }

    @Test
    void testDuplicateNode() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID_2, "node2", userId);
        NetworkModificationNode node3 = createNetworkModificationNode(study1Uuid, rootNode.getId(), UUID.randomUUID(), VARIANT_ID, "node3", BuildStatus.BUILT, userId);
        NetworkModificationNode emptyNode = createNetworkModificationNode(study1Uuid, rootNode.getId(), EMPTY_MODIFICATION_GROUP_UUID, VARIANT_ID_2, "emptyNode", userId);

        assertEquals(0, rootNode.getChildren().get(0).getColumnPosition());
        assertEquals(1, node3.getColumnPosition());
        assertEquals(0, node1.getColumnPosition());
        assertEquals(1, node2.getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   node3
         *     /        \
         *  node1      node2
         */

        // add modification on node "node1"
        String createTwoWindingsTransformerAttributes = "{\"type\":\"" + ModificationType.TWO_WINDINGS_TRANSFORMER_CREATION
                + "\",\"equipmentId\":\"2wtId\",\"equipmentName\":\"2wtName\",\"seriesResistance\":\"10\",\"seriesReactance\":\"10\",\"magnetizingConductance\":\"100\","
                        + "\"magnetizingSusceptance\":\"100\",\"ratedVoltage1\":\"480\",\"ratedVoltage2\":\"380\",\"voltageLevelId1\":\"CHOO5P6\",\"busOrBusbarSectionId1\":\"CHOO5P6_1\","
                                + "\"voltageLevelId2\":\"CHOO5P6\",\"busOrBusbarSectionId2\":\"CHOO5P6_1\"}";
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node1.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createTwoWindingsTransformerAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node1.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node1.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        Pair<String, List<ModificationApplicationContext>> modificationBody = Pair.of(createTwoWindingsTransformerAttributes,
                List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node1.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        // add modification on node "node2"
        String createLoadAttributes = "{\"type\":\"" + ModificationType.LOAD_CREATION
                + "\",\"loadId\":\"loadId1\",\"loadName\":\"loadName1\",\"loadType\":\"UNDEFINED\",\"activePower\":\"100.0\",\"reactivePower\":\"50.0\",\"voltageLevelId\":\"idVL1\","
                        + "\"busId\":\"idBus1\"}";
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node2.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createLoadAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node2.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node2.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        modificationBody = Pair.of(createLoadAttributes, List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node2.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        rootNetworkNodeInfoService.updateRootNetworkNode(node2.getId(), studyTestUtils.getOneRootNetworkUuid(study1Uuid),
            RootNetworkNodeInfo.builder()
                .loadFlowResultUuid(UUID.randomUUID())
                .securityAnalysisResultUuid(UUID.randomUUID())
                .stateEstimationResultUuid(UUID.randomUUID())
                .pccMinResultUuid(UUID.randomUUID())
                .build()
        );

        //node2 should not have any child
        List<NodeEntity> allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        assertEquals(0, allNodes.stream().filter(nodeEntity -> nodeEntity.getParentNode() != null && nodeEntity.getParentNode().getIdNode().equals(node2.getId())).count());

        // duplicate the node1 after node2
        UUID duplicatedNodeUuid = duplicateNode(study1Uuid, study1Uuid, node1, node2.getId(), InsertMode.AFTER, true, userId);

        Map<UUID, AbstractNode> allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(modificationNodeUuid).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node3.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node2.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(duplicatedNodeUuid).getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   node3
         *     /        \
         *  node1      node2
         *              \
         *              duplicatedNode
         */

        //node2 should now have 1 child
        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        assertEquals(1, allNodes.stream()
            .filter(nodeEntity -> nodeEntity.getParentNode() != null
                && nodeEntity.getIdNode().equals(duplicatedNodeUuid)
                && nodeEntity.getParentNode().getIdNode().equals(node2.getId()))
            .count());

        // duplicate the node2 before node1
        UUID duplicatedNodeUuid2 = duplicateNode(study1Uuid, study1Uuid, node2, node1.getId(), InsertMode.BEFORE, true, userId);
        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        assertEquals(1, allNodes.stream()
            .filter(nodeEntity -> nodeEntity.getParentNode() != null
                && nodeEntity.getIdNode().equals(duplicatedNodeUuid2)
                && nodeEntity.getParentNode().getIdNode().equals(modificationNodeUuid))
            .count());

        //now the tree looks like root -> modificationNode -> duplicatedNode2 -> node1 -> node2 -> duplicatedNode1
        allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(modificationNodeUuid).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node3.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(duplicatedNodeUuid2).getColumnPosition());
        assertEquals(0, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node2.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(duplicatedNodeUuid).getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   node3
         *     /                \
         *  duplicatedNode2      node2
         *     /                  \
         *   node1                duplicatedNode
         */

        //duplicate node1 in a new branch starting from duplicatedNode2
        UUID duplicatedNodeUuid3 = duplicateNode(study1Uuid, study1Uuid, node1, duplicatedNodeUuid2, InsertMode.CHILD, true, userId);
        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        //expect to have modificationNode as a parent
        assertEquals(1, allNodes.stream()
            .filter(nodeEntity -> nodeEntity.getParentNode() != null
                && nodeEntity.getIdNode().equals(duplicatedNodeUuid3)
                && nodeEntity.getParentNode().getIdNode().equals(duplicatedNodeUuid2))
            .count());
        //and expect that no other node has the new branch create node as parent
        assertEquals(0, allNodes.stream().filter(nodeEntity -> nodeEntity.getParentNode() != null && nodeEntity.getParentNode().getIdNode().equals(duplicatedNodeUuid3)).count());

        allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        assertEquals(0, allNodesInfos.get(modificationNodeUuid).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node3.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(duplicatedNodeUuid2).getColumnPosition());
        assertEquals(0, allNodesInfos.get(node1.getId()).getColumnPosition());
        assertEquals(1, allNodesInfos.get(duplicatedNodeUuid3).getColumnPosition());
        assertEquals(1, allNodesInfos.get(node2.getId()).getColumnPosition());
        assertEquals(0, allNodesInfos.get(duplicatedNodeUuid).getColumnPosition());
        /*
         *                 rootNode
         *              /           \
         * modificationNode         node3
         *     /                        \
         *  duplicatedNode2             node2
         *     /        \                   \
         *   node1  duplicatedNodeUuid3    duplicatedNode
         */

        //try copy non-existing node and expect not found
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCopyUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}&sourceStudyUuid={sourceStudyUuid}",
                study1Uuid, UUID.randomUUID(), node1.getId(), InsertMode.AFTER, study1Uuid)
                )
            .andExpect(status().isNotFound());

        //try to copy to a non-existing position and expect not found
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCopyUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}&sourceStudyUuid={sourceStudyUuid}",
                study1Uuid, node1.getId(), UUID.randomUUID(), InsertMode.AFTER, study1Uuid)
                )
            .andExpect(status().isNotFound());

        //try to copy to before the root node and expect forbidden
        mockMvc.perform(post(STUDIES_URL +
                    "/{studyUuid}/tree/nodes?nodeToCopyUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}&sourceStudyUuid={sourceStudyUuid}",
                study1Uuid, node1.getId(), rootNode.getId(), InsertMode.BEFORE, study1Uuid)
                )
            .andExpect(status().isForbidden());

        // Test Built status when duplicating an empty node
        UUID rootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        assertEquals(BuildStatus.BUILT, networkModificationTreeService.getNodeBuildStatus(node3.getId(), rootNetworkUuid).getGlobalBuildStatus());
        duplicateNode(study1Uuid, study1Uuid, emptyNode, node3.getId(), InsertMode.BEFORE, false, userId);
        assertEquals(BuildStatus.BUILT, networkModificationTreeService.getNodeBuildStatus(node3.getId(), rootNetworkUuid).getGlobalBuildStatus());

        // copies within the study are not checked against its shared modifications
        WireMockUtilsCriteria.verifyPostRequest(wireMockServer, WireMockStubs.ROOT_NETWORK_TAGS_AUTHORIZED_URL, Map.of(), 0);
    }

    @Test
    void testDuplicateSubtree() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(study1Uuid, node1.getId(), VARIANT_ID_2, "node2", userId);
        NetworkModificationNode node3 = createNetworkModificationNode(study1Uuid, node2.getId(), UUID.randomUUID(), VARIANT_ID, "node3", BuildStatus.BUILT, userId);
        NetworkModificationNode node4 = createNetworkModificationNode(study1Uuid, rootNode.getId(), EMPTY_MODIFICATION_GROUP_UUID, VARIANT_ID_2, "emptyNode", userId);

        assertEquals(0, rootNode.getChildren().get(0).getColumnPosition());
        assertEquals(1, node4.getColumnPosition());
        assertEquals(0, node1.getColumnPosition());
        assertEquals(0, node2.getColumnPosition());
        assertEquals(0, node3.getColumnPosition());
        /*
         *              rootNode
         *              /      \
         * modificationNode   node4
         *      /
         *  node1
         *     /
         *  node2
         *     /
         *   node3
         */

        // add modification on node "node1" (not built) -> invalidation of node 3
        String createTwoWindingsTransformerAttributes = "{\"type\":\"" + ModificationType.TWO_WINDINGS_TRANSFORMER_CREATION
                + "\",\"equipmentId\":\"2wtId\",\"equipmentName\":\"2wtName\",\"seriesResistance\":\"10\",\"seriesReactance\":\"10\",\"magnetizingConductance\":\"100\","
                        + "\"magnetizingSusceptance\":\"100\",\"ratedVoltage1\":\"480\",\"ratedVoltage2\":\"380\",\"voltageLevelId1\":\"CHOO5P6\",\"busOrBusbarSectionId1\":\"CHOO5P6_1\","
                                + "\"voltageLevelId2\":\"CHOO5P6\",\"busOrBusbarSectionId2\":\"CHOO5P6_1\"}";
        UUID deleteModificationIndexStub = wireMockStubs.stubNetworkModificationDeleteIndex();
        UUID stubDeleteReportsId = wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/reports"))
            .willReturn(WireMock.ok())).getId();
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node1.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createTwoWindingsTransformerAttributes)
                )
            .andExpect(status().isOk());

        checkNodeBuildStatusUpdatedMessageReceived(study1Uuid, List.of(node3.getId()));
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node1.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node1.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        Pair<String, List<ModificationApplicationContext>> modificationBody = Pair.of(createTwoWindingsTransformerAttributes,
                List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node1.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));
        wireMockStubs.verifyNetworkModificationDeleteIndex(deleteModificationIndexStub);

        // Invalidation node 3
        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(node3.getId(), firstRootNetworkUuid).getGlobalBuildStatus());

        wireMockStubs.verifyDeleteReports(stubDeleteReportsId, 1);

        // add modification on node "node2"
        String createLoadAttributes = "{\"type\":\"" + ModificationType.LOAD_CREATION
                + "\",\"loadId\":\"loadId1\",\"loadName\":\"loadName1\",\"loadType\":\"UNDEFINED\",\"activePower\":\"100.0\",\"reactivePower\":\"50.0\",\"voltageLevelId\":\"idVL1\","
                        + "\"busId\":\"idBus1\"}";
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node2.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createLoadAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node2.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node2.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        modificationBody = Pair.of(createLoadAttributes, List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node2.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        rootNetworkNodeInfoService.updateRootNetworkNode(node2.getId(), firstRootNetworkUuid,
            RootNetworkNodeInfo.builder()
                .nodeBuildStatus(NodeBuildStatus.from(BuildStatus.BUILT))
                .loadFlowResultUuid(UUID.randomUUID())
                .securityAnalysisResultUuid(UUID.randomUUID())
                .stateEstimationResultUuid(UUID.randomUUID())
                .pccMinResultUuid(UUID.randomUUID())
                .build()
        );

        //node 4 should not have any children
        List<NodeEntity> allNodes = networkModificationTreeService.getAllNodes(study1Uuid);
        assertEquals(0, allNodes.stream().filter(nodeEntity -> nodeEntity.getParentNode() != null && nodeEntity.getParentNode().getIdNode().equals(node4.getId())).count());

        // duplicate the node1 after node4
        List<UUID> allNodesUuidsBeforeDuplication = networkModificationTreeService.getAllNodes(study1Uuid)
                .stream().map(NodeEntity::getIdNode)
                .toList();
        UUID stubDuplicateUuid = wireMockStubs.stubDuplicateModificationGroup();
        UUID stubRecreateReferencesUuid = wireMockStubs.stubCreateSharingLinks();

        mockMvc.perform(post(STUDIES_URL +
                    "/{study1Uuid}/tree/subtrees?subtreeToCopyParentNodeUuid={parentNodeToCopy}&referenceNodeUuid={referenceNodeUuid}&sourceStudyUuid={sourceStudyUuid}",
                study1Uuid, node1.getId(), node4.getId(), study1Uuid)
                )
            .andExpect(status().isOk());

        List<UUID> nodesAfterDuplication = networkModificationTreeService.getAllNodes(study1Uuid).stream().map(NodeEntity::getIdNode).collect(Collectors.toList());
        nodesAfterDuplication.removeAll(allNodesUuidsBeforeDuplication);
        assertEquals(3, nodesAfterDuplication.size());

        checkSubtreeCreatedMessageSent(study1Uuid, nodesAfterDuplication.get(0), node4.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        wireMockStubs.verifyDuplicateModificationGroup(stubDuplicateUuid, 3);
        wireMockStubs.verifyCreateSharingLinks(stubRecreateReferencesUuid, 3);
        // copies within the study are not checked against its shared modifications
        WireMockUtilsCriteria.verifyPostRequest(wireMockServer, WireMockStubs.ROOT_NETWORK_TAGS_AUTHORIZED_URL, Map.of(), 0);

        Map<UUID, AbstractNode> allNodesInfos = networkModificationTreeService.getAllStudyNodesByUuid(study1Uuid);
        networkModificationTreeService.getAllChildrenUuids(node4.getId()).forEach(childUuid ->
            assertEquals(0, allNodesInfos.get(childUuid).getColumnPosition())
        );
        /*
         *              rootNode
         *              /      \
         * modificationNode   node4
         *      /               \
         *  node1               duplicate node1
         *     /                    \
         *  node2               duplicate node2
         *     /                    \
         *   node3              duplicate node3
         */

        mockMvc.perform(get(STUDIES_URL +
                "/{studyUuid}/subtree?parentNodeUuid={parentSubtreeNode}",
            study1Uuid, nodesAfterDuplication.get(0))
            ).andExpect(status().isOk());

        mockMvc.perform(get(STUDIES_URL +
                "/{studyUuid}/subtree?parentNodeUuid={parentSubtreeNode}",
            study1Uuid, UUID.randomUUID())
            ).andExpect(status().isNotFound());

        allNodes = networkModificationTreeService.getAllNodes(study1Uuid);

        //first root children should still have a children
        assertEquals(1, allNodes.stream()
            .filter(nodeEntity -> nodeEntity.getParentNode() != null
                && nodeEntity.getIdNode().equals(node1.getId())
                && nodeEntity.getParentNode().getIdNode().equals(modificationNodeUuid))
            .count());

        //node4 should now have 1 child
        assertEquals(1, allNodes.stream()
            .filter(nodeEntity -> nodeEntity.getParentNode() != null
                && nodeEntity.getIdNode().equals(nodesAfterDuplication.get(0))
                && nodeEntity.getParentNode().getIdNode().equals(node4.getId()))
            .count());

        //node2 should be built
        assertEquals(BuildStatus.BUILT, networkModificationTreeService.getNodeBuildStatus(node2.getId(), firstRootNetworkUuid).getGlobalBuildStatus());
        //duplicated node2 should now be not built
        assertEquals(BuildStatus.NOT_BUILT, networkModificationTreeService.getNodeBuildStatus(nodesAfterDuplication.get(1), firstRootNetworkUuid).getGlobalBuildStatus());

        //try copy non-existing node and expect not found
        mockMvc.perform(post(STUDIES_URL +
                    "/{targetStudyUuid}/tree/subtrees?subtreeToCopyParentNodeUuid={parentNodeToCopy}&referenceNodeUuid={referenceNodeUuid}&sourceStudyUuid={sourceStudyUuid}",
                study1Uuid, UUID.randomUUID(), node1.getId(), study1Uuid)
                )
            .andExpect(status().isNotFound());

        //try to copy to a non-existing position and expect not found
        mockMvc.perform(post(STUDIES_URL +
                    "/{targetStudyUuid}/tree/subtrees?subtreeToCopyParentNodeUuid={parentNodeToCopy}&referenceNodeUuid={referenceNodeUuid}&sourceStudyUuid={sourceStudyUuid}",
                study1Uuid, node1.getId(), UUID.randomUUID(), study1Uuid)
                )
            .andExpect(status().isNotFound());
    }

    @Test
    void testDuplicateNodeBetweenStudies() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID_2, "node2", userId);

        UUID study2Uuid = createStudyWithStubs(userId, CASE_UUID);
        RootNode study2RootNode = networkModificationTreeService.getStudyTree(study2Uuid, null);
        UUID study2ModificationNodeUuid = study2RootNode.getChildren().get(0).getId();
        NetworkModificationNode study2Node2 = createNetworkModificationNode(study2Uuid, study2ModificationNodeUuid, VARIANT_ID_2, "node2", userId);

        // add modification on study 1 node "node1"
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        String createTwoWindingsTransformerAttributes = "{\"type\":\"" + ModificationType.TWO_WINDINGS_TRANSFORMER_CREATION
                + "\",\"equipmentId\":\"2wtId\",\"equipmentName\":\"2wtName\",\"seriesResistance\":\"10\",\"seriesReactance\":\"10\",\"magnetizingConductance\":\"100\","
                        + "\"magnetizingSusceptance\":\"100\",\"ratedVoltage1\":\"480\",\"ratedVoltage2\":\"380\",\"voltageLevelId1\":\"CHOO5P6\",\"busOrBusbarSectionId1\":\"CHOO5P6_1\","
                                + "\"voltageLevelId2\":\"CHOO5P6\",\"busOrBusbarSectionId2\":\"CHOO5P6_1\"}";
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node1.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createTwoWindingsTransformerAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node1.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node1.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        Pair<String, List<ModificationApplicationContext>> modificationBody = Pair.of(createTwoWindingsTransformerAttributes,
                List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node1.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        // add modification on node "node2"
        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        String createLoadAttributes = "{\"type\":\"" + ModificationType.LOAD_CREATION
                + "\",\"loadId\":\"loadId1\",\"loadName\":\"loadName1\",\"loadType\":\"UNDEFINED\",\"activePower\":\"100.0\",\"reactivePower\":\"50.0\",\"voltageLevelId\":\"idVL1\","
                        + "\"busId\":\"idBus1\"}";
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node2.getId(), firstRootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createLoadAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node2.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node2.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        modificationBody = Pair.of(createLoadAttributes, List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(firstRootNetworkUuid, node2.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        //study 2 node2 should not have any child
        List<NodeEntity> allNodes = networkModificationTreeService.getAllNodes(study2Uuid);
        assertEquals(0, allNodes.stream().filter(nodeEntity -> nodeEntity.getParentNode() != null && nodeEntity.getParentNode().getIdNode().equals(study2Node2.getId())).count());

        // duplicate the node1 from study 1 after node2 from study 2
        UUID duplicatedNodeUuid = duplicateNode(study1Uuid, study2Uuid, node1, study2Node2.getId(), InsertMode.AFTER, true, userId);
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlPathEqualTo(WireMockStubs.ROOT_NETWORK_TAGS_AUTHORIZED_URL))
                .withRequestBody(WireMock.matchingJsonPath("$.containerUuids[0]", WireMock.equalTo(node1.getModificationGroupUuid().toString()))));

        //node2 should now have 1 child
        allNodes = networkModificationTreeService.getAllNodes(study2Uuid);
        assertEquals(1, allNodes.stream()
            .filter(nodeEntity -> nodeEntity.getParentNode() != null
                && nodeEntity.getIdNode().equals(duplicatedNodeUuid)
                && nodeEntity.getParentNode().getIdNode().equals(study2Node2.getId()))
            .count());

        // copy the subtree of node1 and node2 from study 1 under the first node of study 2: all its groups are checked
        List<UUID> study2NodesBeforeSubtreeCopy = networkModificationTreeService.getAllNodes(study2Uuid).stream().map(NodeEntity::getIdNode).toList();
        UUID stubDuplicateUuid = wireMockStubs.stubDuplicateModificationGroup();
        UUID stubRecreateReferencesUuid = wireMockStubs.stubCreateSharingLinks();
        mockMvc.perform(post(STUDIES_URL +
                    "/{targetStudyUuid}/tree/subtrees?subtreeToCopyParentNodeUuid={parentNodeToCopy}&referenceNodeUuid={referenceNodeUuid}&sourceStudyUuid={sourceStudyUuid}",
                study2Uuid, modificationNodeUuid, study2ModificationNodeUuid, study1Uuid)
                )
            .andExpect(status().isOk());
        List<UUID> copiedNodeUuids = networkModificationTreeService.getAllNodes(study2Uuid).stream().map(NodeEntity::getIdNode)
                .filter(nodeUuid -> !study2NodesBeforeSubtreeCopy.contains(nodeUuid)).toList();
        assertEquals(3, copiedNodeUuids.size());
        checkSubtreeCreatedMessageSent(study2Uuid, copiedNodeUuids.getFirst(), study2ModificationNodeUuid);
        checkElementUpdatedMessageSent(study2Uuid, userId);
        wireMockStubs.verifyDuplicateModificationGroup(stubDuplicateUuid, 3);
        wireMockStubs.verifyCreateSharingLinks(stubRecreateReferencesUuid, 3);
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlPathEqualTo(WireMockStubs.ROOT_NETWORK_TAGS_AUTHORIZED_URL))
                .withRequestBody(WireMock.matchingJsonPath("$.containerUuids[?(@ == '" + node1.getModificationGroupUuid() + "')]"))
                .withRequestBody(WireMock.matchingJsonPath("$.containerUuids[?(@ == '" + node2.getModificationGroupUuid() + "')]")));
    }

    private UUID duplicateNode(UUID sourceStudyUuid, UUID targetStudyUuid, NetworkModificationNode nodeToCopy, UUID referenceNodeUuid, InsertMode insertMode, boolean checkMessagesForStatusModels,
            String userId) throws Exception {
        List<UUID> allNodesBeforeDuplication = networkModificationTreeService.getAllNodes(targetStudyUuid).stream().map(NodeEntity::getIdNode).collect(Collectors.toList());
        UUID stubGetCountUuid = wireMockStubs.stubNetworkModificationCountGet(nodeToCopy.getModificationGroupUuid().toString(),
            EMPTY_MODIFICATION_GROUP_UUID.equals(nodeToCopy.getModificationGroupUuid()) ? 0 : 1);
        UUID stubDuplicateUuid = wireMockStubs.stubDuplicateModificationGroup();
        UUID stubRecreateReferencesUuid = wireMockStubs.stubCreateSharingLinks();
        if (sourceStudyUuid.equals(targetStudyUuid)) {
            //if source and target are the same no need to pass sourceStudy param
            mockMvc.perform(post(STUDIES_URL +
                        "/{targetStudyUuid}/tree/nodes?nodeToCopyUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}",
                    targetStudyUuid, nodeToCopy.getId(), referenceNodeUuid, insertMode)
                    )
                .andExpect(status().isOk());
        } else {
            mockMvc.perform(post(STUDIES_URL +
                        "/{targetStudyUuid}/tree/nodes?nodeToCopyUuid={nodeUuid}&referenceNodeUuid={referenceNodeUuid}&insertMode={insertMode}&sourceStudyUuid={sourceStudyUuid}",
                    targetStudyUuid, nodeToCopy.getId(), referenceNodeUuid, insertMode, sourceStudyUuid)
                    )
                .andExpect(status().isOk());
        }

        List<UUID> nodesAfterDuplication = networkModificationTreeService.getAllNodes(targetStudyUuid).stream().map(NodeEntity::getIdNode).collect(Collectors.toList());
        nodesAfterDuplication.removeAll(allNodesBeforeDuplication);
        assertEquals(1, nodesAfterDuplication.size());

        TestUtils.receiveStudyUpdate(output, studyUpdateDestination); // nodeCreated

        if (checkMessagesForStatusModels) {
            checkUpdateModelsStatusMessagesReceived(targetStudyUuid, nodesAfterDuplication.get(0));
        }
        checkElementUpdatedMessageSent(targetStudyUuid, userId);

        wireMockStubs.verifyNetworkModificationCountsGet(stubGetCountUuid, nodeToCopy.getModificationGroupUuid().toString());
        wireMockStubs.verifyDuplicateModificationGroup(stubDuplicateUuid, 1);
        wireMockStubs.verifyCreateSharingLinks(stubRecreateReferencesUuid, 1);

        return nodesAfterDuplication.get(0);
    }

    @Test
    void testGetNodeReportLogs() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);

        wireMockStubs.stubGetReportsLogs(mapper.writeValueAsString(REPORT_PAGE));

        MvcResult mvcResult = mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs?reportId=" + REPORT_ID, studyUuid, firstRootNetworkUuid,
                rootNodeUuid))
            .andExpect(status().isOk()).andReturn();
        String resultAsString = mvcResult.getResponse().getContentAsString();
        List<ReportLog> reportLogs = mapper.readValue(resultAsString, new TypeReference<ReportPage>() { }).content();
        assertEquals(1, reportLogs.size());
        assertThat(reportLogs.get(0), new MatcherReportLog(REPORT_LOGS.getFirst()));
        wireMockStubs.verifyGetReportLogs(REPORT_ID.toString());

        //test with severityFilter and messageFilter param
        mvcResult = mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs?reportId=" + REPORT_ID + "&severityLevels=WARN&message=testMsgFilter",
                studyUuid, firstRootNetworkUuid, rootNodeUuid))
            .andExpect(status().isOk()).andReturn();
        resultAsString = mvcResult.getResponse().getContentAsString();
        reportLogs = mapper.readValue(resultAsString, new TypeReference<ReportPage>() { }).content();
        assertEquals(1, reportLogs.size());
        assertThat(reportLogs.get(0), new MatcherReportLog(REPORT_LOGS.getFirst()));
        wireMockStubs.verifyGetReportLogs(REPORT_ID.toString(), "WARN", "testMsgFilter");
    }

    @Test
    void testGetPagedNodeReportLogs() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);

        wireMockStubs.stubGetReportsLogs(mapper.writeValueAsString(REPORT_PAGE));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs?reportId=" + REPORT_ID + "&paged=true&page=1&size=10", studyUuid,
                firstRootNetworkUuid, rootNodeUuid))
            .andExpect(status().isOk());
        wireMockStubs.verifyGetReportLogsPaged(REPORT_ID.toString(), 1, 10);

        //test with severityFilter and messageFilter param
        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs?reportId=" + REPORT_ID
                + "&paged=true&page=1&size=10&severityLevels=WARN&message=testMsgFilter", studyUuid, firstRootNetworkUuid, rootNodeUuid))
            .andExpect(status().isOk());
        wireMockStubs.verifyGetReportLogsPaged(REPORT_ID.toString(), 1, 10, "WARN", "testMsgFilter");
    }

    @Test
    void testGetParentNodesReportLogs() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(studyUuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        AbstractNode modificationNode = rootNode.getChildren().get(0);
        NetworkModificationNode node1 = createNetworkModificationNode(studyUuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(studyUuid, node1.getId(), VARIANT_ID_2, "node2", userId);
        createNetworkModificationNode(studyUuid, modificationNodeUuid, VARIANT_ID_3, "node3", userId);
        UUID rootNodeReportId = networkModificationTreeService.getReportUuid(rootNode.getId(), firstRootNetworkUuid).orElseThrow();
        UUID modificationNodeReportId = networkModificationTreeService.getReportUuid(modificationNode.getId(), firstRootNetworkUuid).orElseThrow();
        UUID node1ReportId = networkModificationTreeService.getReportUuid(node1.getId(), firstRootNetworkUuid).orElseThrow();
        UUID node2ReportId = networkModificationTreeService.getReportUuid(node2.getId(), firstRootNetworkUuid).orElseThrow();

        UUID stubGetReportLogsId = wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/reports/logs"))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(REPORT_PAGE)))).getId();

        //          root
        //           |
        //     modificationNode
        //           |
        //         node1
        //         /   \
        //     node2  node3

        //get logs of node2 and all its parents (should not get node3 logs)
        MvcResult mvcResult = mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs", studyUuid, firstRootNetworkUuid,
                node2.getId()))
            .andExpect(status().isOk()).andReturn();
        String resultAsString = mvcResult.getResponse().getContentAsString();
        List<ReportLog> reportLogs = mapper.readValue(resultAsString, new TypeReference<ReportPage>() { }).content();
        assertEquals(1, reportLogs.size());
        wireMockStubs.verifyGetReportLogs(stubGetReportLogsId, List.of(rootNodeReportId, modificationNodeReportId, node1ReportId, node2ReportId));

        //get logs of node2 and all its parents (should not get node3 logs) with severityFilter and messageFilter param
        mvcResult = mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs?severityLevels=WARN&message=testMsgFilter", studyUuid,
                firstRootNetworkUuid, node2.getId()))
            .andExpect(status().isOk()).andReturn();
        resultAsString = mvcResult.getResponse().getContentAsString();
        reportLogs = mapper.readValue(resultAsString, new TypeReference<ReportPage>() { }).content();
        assertEquals(1, reportLogs.size());
        wireMockStubs.verifyGetReportLogs(stubGetReportLogsId, List.of(rootNodeReportId, modificationNodeReportId, node1ReportId, node2ReportId));
    }

    /** Verifies search-term forwarding independently of the message filter. */
    @ParameterizedTest
    @ValueSource(strings = {
        "French",
        "|x|",
        "2 French branch(es) have r > |x| (may cause numerical issues)",
        "A&B",
        "A+B",
        "100%",
        "%41",
        "#test",
        "a=b",
        "{test}",
        "répartition",
        "A\\B",
        "logs/search",
        ": euro"
    })
    void testGetSearchTermMatchesInMultipleFilteredLogs(String searchTerm) throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(studyUuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().getFirst().getId();
        AbstractNode modificationNode = rootNode.getChildren().getFirst();
        NetworkModificationNode node1 = createNetworkModificationNode(studyUuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(studyUuid, node1.getId(), VARIANT_ID_2, "node2", userId);
        UUID rootNodeReportId = networkModificationTreeService.getReportUuid(rootNode.getId(), firstRootNetworkUuid).orElseThrow();
        UUID modificationNodeReportId = networkModificationTreeService.getReportUuid(modificationNode.getId(), firstRootNetworkUuid).orElseThrow();
        UUID node1ReportId = networkModificationTreeService.getReportUuid(node1.getId(), firstRootNetworkUuid).orElseThrow();
        UUID node2ReportId = networkModificationTreeService.getReportUuid(node2.getId(), firstRootNetworkUuid).orElseThrow();

        String reportPath = "/v1/reports/logs/search";
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(reportPath))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(List.of()))));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search",
                studyUuid, firstRootNetworkUuid, node2.getId())
                .param("searchTerm", searchTerm)
                .param("pageSize", "10")
                .param("severityLevels", "WARN", "INFO"))
            .andExpect(status().isOk());

        ReportLogSearchWireMockVerifier.verifyGetRequest(wireMockServer, reportPath, Map.of(
            "reportIds", List.of(rootNodeReportId.toString(), modificationNodeReportId.toString(), node1ReportId.toString(), node2ReportId.toString()),
            "searchTerm", List.of(searchTerm),
            "pageSize", List.of("10"),
            "severityLevels", List.of("WARN", "INFO")
        ));
    }

    /** Verifies that the multiple-report route preserves the message-filter encoding contract. */
    @Test
    void testGetSearchTermMatchesInMultipleFilteredLogsWithMessageFilter() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(studyUuid, null);
        AbstractNode modificationNode = rootNode.getChildren().getFirst();
        NetworkModificationNode node1 = createNetworkModificationNode(studyUuid, modificationNode.getId(), VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(studyUuid, node1.getId(), VARIANT_ID_2, "node2", userId);
        List<UUID> reportIds = List.of(
            networkModificationTreeService.getReportUuid(rootNode.getId(), firstRootNetworkUuid).orElseThrow(),
            networkModificationTreeService.getReportUuid(modificationNode.getId(), firstRootNetworkUuid).orElseThrow(),
            networkModificationTreeService.getReportUuid(node1.getId(), firstRootNetworkUuid).orElseThrow(),
            networkModificationTreeService.getReportUuid(node2.getId(), firstRootNetworkUuid).orElseThrow()
        );
        String reportPath = "/v1/reports/logs/search";
        String messageFilter = "A&B + %41 {filter} répartition";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(reportPath))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(List.of()))));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search",
                studyUuid, firstRootNetworkUuid, node2.getId())
                .param("searchTerm", "French")
                .param("pageSize", "10")
                .param("severityLevels", "WARN", "INFO")
                .param("message", messageFilter))
            .andExpect(status().isOk());

        ReportLogSearchWireMockVerifier.verifyGetRequest(wireMockServer, reportPath, Map.of(
            "reportIds", reportIds.stream().map(UUID::toString).toList(),
            "searchTerm", List.of("French"),
            "pageSize", List.of("10"),
            "severityLevels", List.of("WARN", "INFO"),
            "message", List.of(URLEncoder.encode(messageFilter, StandardCharsets.UTF_8))
        ));
    }

    /** Verifies that absent optional filters produce no extra report-server query parameters. */
    @Test
    void testGetSearchTermMatchesInMultipleFilteredLogsWithoutOptionalFilters() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        RootNode rootNode = networkModificationTreeService.getStudyTree(studyUuid, null);
        AbstractNode modificationNode = rootNode.getChildren().getFirst();
        NetworkModificationNode node1 = createNetworkModificationNode(studyUuid, modificationNode.getId(), VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(studyUuid, node1.getId(), VARIANT_ID_2, "node2", userId);
        List<UUID> reportIds = List.of(
            networkModificationTreeService.getReportUuid(rootNode.getId(), firstRootNetworkUuid).orElseThrow(),
            networkModificationTreeService.getReportUuid(modificationNode.getId(), firstRootNetworkUuid).orElseThrow(),
            networkModificationTreeService.getReportUuid(node1.getId(), firstRootNetworkUuid).orElseThrow(),
            networkModificationTreeService.getReportUuid(node2.getId(), firstRootNetworkUuid).orElseThrow()
        );
        String reportPath = "/v1/reports/logs/search";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(reportPath))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(List.of()))));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search",
                studyUuid, firstRootNetworkUuid, node2.getId())
                .param("searchTerm", "French")
                .param("pageSize", "10"))
            .andExpect(status().isOk());

        ReportLogSearchWireMockVerifier.verifyGetRequest(wireMockServer, reportPath, Map.of(
            "reportIds", reportIds.stream().map(UUID::toString).toList(),
            "searchTerm", List.of("French"),
            "pageSize", List.of("10")
        ));
    }

    protected void checkComputationStatusMessageReceived() {
        // all_computation_status
        assertNotNull(TestUtils.receiveStudyUpdate(output, studyUpdateDestination, StudyTest.TIMEOUT));
    }

    private void checkNodeBuildStatusUpdatedMessageReceived(UUID studyUuid, List<UUID> nodesUuids) {
        Message<byte[]> messageStatus = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals("", new String(messageStatus.getPayload()));
        MessageHeaders headersStatus = messageStatus.getHeaders();
        assertEquals(studyUuid, headersStatus.get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(new TreeSet<>(nodesUuids), new TreeSet<>((List) headersStatus.get(NotificationService.HEADER_NODES)));
        assertEquals(NotificationService.NODE_BUILD_STATUS_UPDATED, headersStatus.get(NotificationService.HEADER_UPDATE_TYPE));
    }

    private void checkSubtreeMovedMessageSent(UUID studyUuid, UUID movedNodeUuid, UUID referenceNodeUuid) {
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals(NotificationService.SUBTREE_MOVED, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(studyUuid, message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(movedNodeUuid, message.getHeaders().get(NotificationService.HEADER_MOVED_NODE));
        assertEquals(referenceNodeUuid, message.getHeaders().get(NotificationService.HEADER_PARENT_NODE));

    }

    private void checkSubtreeCreatedMessageSent(UUID studyUuid, UUID newNodeUuid, UUID referenceNodeUuid) {
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals(NotificationService.SUBTREE_CREATED, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(studyUuid, message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(newNodeUuid, message.getHeaders().get(NotificationService.HEADER_NEW_NODE));
        assertEquals(referenceNodeUuid, message.getHeaders().get(NotificationService.HEADER_PARENT_NODE));

    }

    @Test
    void testGetNodesInfos() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID study2Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID root1Uuid = networkModificationTreeService.getStudyTree(study1Uuid, null).getId();
        UUID root2Uuid = networkModificationTreeService.getStudyTree(study2Uuid, null).getId();

        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, root1Uuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(study2Uuid, root2Uuid, VARIANT_ID_2, "node2", userId);
        UUID unknownNodeUuid = UUID.randomUUID();

        MvcResult result = mockMvc.perform(get("/v1/nodes/infos")
                        .param("ids", node1.getId().toString(), node2.getId().toString(), unknownNodeUuid.toString()))
                .andExpect(status().isOk())
                .andReturn();

        List<NodeInfos> nodesInfos = mapper.readValue(result.getResponse().getContentAsString(), new TypeReference<>() { });

        // the unknown node uuid is omitted, each node carries its own study
        assertEquals(2, nodesInfos.size());
        Map<UUID, NodeInfos> infosByNodeUuid = nodesInfos.stream().collect(Collectors.toMap(NodeInfos::nodeUuid, Function.identity()));
        assertEquals(new NodeInfos(node1.getId(), "node1", study1Uuid), infosByNodeUuid.get(node1.getId()));
        assertEquals(new NodeInfos(node2.getId(), "node2", study2Uuid), infosByNodeUuid.get(node2.getId()));
    }

    @Test
    void testGetRootNetworkTags() throws Exception {
        String userId = "userId";
        UUID study1Uuid = createStudyWithStubs(userId, CASE_UUID);
        UUID study2Uuid = createStudyWithStubs(userId, CASE_UUID);
        // study 1 is multi-root, study 2 stays mono-root: both are returned
        StudyEntity study1 = studyRepository.findById(study1Uuid).orElseThrow();
        study1.setMonoRoot(false);
        studyRepository.save(study1);

        MvcResult result = mockMvc.perform(post("/v1/studies/root-network-tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(List.of(study1Uuid, study2Uuid, UUID.randomUUID()))))
                .andExpect(status().isOk())
                .andReturn();

        Map<UUID, List<String>> tagsByStudy = mapper.readValue(result.getResponse().getContentAsString(), new TypeReference<>() { });
        Map<UUID, Set<String>> expected = Stream.of(study1Uuid, study2Uuid)
                .collect(Collectors.toMap(Function.identity(), studyUuid -> rootNetworkRepository.findAllByStudyId(studyUuid).stream()
                        .map(RootNetworkEntity::getTag).collect(Collectors.toSet())));
        assertEquals(expected, tagsByStudy.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> Set.copyOf(entry.getValue()))));
    }
}
