/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.dto.ReferenceAttributes;
import org.gridsuite.study.server.nodeactivity.BatchActionType;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.nodeactivity.NodeActivityService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.service.common.ComputationParametersService;
import org.gridsuite.study.server.service.directory.DirectoryService;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.loadflow.LoadFlowService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.messaging.Message;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.gridsuite.study.server.dto.ReferenceAttributes.ReferenceType.STUDY_NODE;
import static org.gridsuite.study.server.dto.ReferenceAttributes.ReferenceType.STUDY_NODE_NETWORK_MODIFICATION;
import static org.gridsuite.study.server.nodeactivity.NodeActivityType.EDIT_MODIFICATIONS;
import static org.mockito.Mockito.*;

/**
 * @author Souissi Maissa <souissi.maissa at rte-france.com>
 */
@SpringBootTest
@DisableElasticsearch
class ConsumerServiceSharedElementUpdateTest {

    @MockitoBean
    private NotificationService notificationService;
    @MockitoBean
    private StudyService studyService;
    @MockitoBean
    private CaseService caseService;
    @MockitoBean
    private LoadFlowRestService loadFlowRestService;
    @MockitoBean
    private NetworkModificationTreeService networkModificationTreeService;
    @MockitoBean
    private NetworkModificationService networkModificationService;
    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;
    @MockitoBean
    private StudyConfigService studyConfigService;
    @MockitoBean
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;
    @MockitoBean
    private RootNetworkService rootNetworkService;
    @MockitoBean
    private DirectoryService directoryService;
    @MockitoBean
    private ComputationParametersService computationParametersService;
    @MockitoBean
    private UserAdminService userAdminService;
    @MockitoBean
    private LoadFlowService loadFlowService;
    @MockitoSpyBean
    private NodeActivityRunnerService nodeActivityRunnerService;
    @MockitoBean
    private NodeActivityService nodeActivityService;

    @Autowired
    private ConsumerService consumerService;

    private Consumer<Message<Map<ReferenceAttributes.ReferenceType, List<ReferenceAttributes>>>> consumeSharedElementUpdate;

    private final UUID studyUuid = UUID.randomUUID();

    @BeforeEach
    void setup() {
        consumeSharedElementUpdate = consumerService.consumeSharedElementUpdate();
        when(networkModificationTreeService.getStudyUuidForNodeId(any(UUID.class))).thenReturn(studyUuid);
    }

    @Test
    void testBatchAction() {
        UUID nodeUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
            List.of(createStudyNodeReference(modificationUuid, nodeUuid)), List.of()));

        verify(nodeActivityRunnerService, times(1)).runBatchAction(BatchActionType.INVALIDATE_NODE_TREE, studyUuid, nodeUuid);
        verify(notificationService).emitSharedModificationsUpdated(studyUuid, nodeUuid, List.of(modificationUuid));
    }

    @Test
    void testStudyNodeReference() {
        UUID nodeUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
                List.of(createStudyNodeReference(modificationUuid, nodeUuid)), List.of()));

        verify(networkModificationTreeService, times(1)).invalidateNodeTree(any(), any());
        verify(networkModificationTreeService).invalidateNodeTree(studyUuid, nodeUuid);
    }

    @Test
    void testNodeCompositeReference() {
        UUID compositeModificationUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
                List.of(), List.of(createCompositeReference(compositeModificationUuid, nodeUuid))));

        verify(networkModificationTreeService, times(1)).invalidateNodeTree(any(), any());
        verify(networkModificationTreeService).invalidateNodeTree(studyUuid, nodeUuid);
    }

    @Test
    void testStudyNodeAndCompositeReferencesInSameNode() {
        UUID nodeUuid = UUID.randomUUID();
        UUID directModificationUuid = UUID.randomUUID();
        UUID compositeModificationUuid = UUID.randomUUID();

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
                List.of(createStudyNodeReference(directModificationUuid, nodeUuid)),
                List.of(createCompositeReference(compositeModificationUuid, nodeUuid))));

        verify(networkModificationTreeService, times(1)).invalidateNodeTree(any(), any());
        verify(networkModificationTreeService).invalidateNodeTree(studyUuid, nodeUuid);
    }

    @Test
    void testStudyNodeAndCompositeReferencesInDifferentNode() {
        UUID node1Uuid = UUID.randomUUID();
        UUID node2Uuid = UUID.randomUUID();
        UUID directModificationUuid = UUID.randomUUID();
        UUID compositeModificationUuid = UUID.randomUUID();

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
            List.of(createStudyNodeReference(directModificationUuid, node1Uuid)),
            List.of(createCompositeReference(compositeModificationUuid, node2Uuid))));

        verify(networkModificationTreeService, times(2)).invalidateNodeTree(any(), any());
        verify(networkModificationTreeService, times(1)).invalidateNodeTree(studyUuid, node1Uuid);
        verify(networkModificationTreeService, times(1)).invalidateNodeTree(studyUuid, node2Uuid);
    }

    @Test
    void testNotificationWithFailure() {
        UUID failingNodeUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID failingModificationUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();

        doThrow(new RuntimeException("node notification failure"))
            .when(nodeActivityRunnerService).runWith(eq(EDIT_MODIFICATIONS), eq(studyUuid), eq(null), eq(List.of(failingNodeUuid)), any(Runnable.class));

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
            List.of(createStudyNodeReference(failingModificationUuid, failingNodeUuid)),
            List.of(createCompositeReference(modificationUuid, nodeUuid))));

        verify(nodeActivityRunnerService, times(2)).runBatchAction(any(), any(), any());
        verify(networkModificationTreeService, times(1)).invalidateNodeTree(any(), any());
        verify(networkModificationTreeService).invalidateNodeTree(studyUuid, nodeUuid);
    }

    @Test
    void testFailureOnOneNodeDoesNotPreventOtherNodesNotification() {
        UUID staleNodeUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID staleModificationUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();

        doThrow(new RuntimeException("Node not found"))
            .when(networkModificationTreeService).getStudyUuidForNodeId(staleNodeUuid);

        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(
            List.of(createStudyNodeReference(staleModificationUuid, staleNodeUuid), createStudyNodeReference(modificationUuid, nodeUuid)),
            List.of()));

        verify(nodeActivityRunnerService, times(1)).runBatchAction(any(), any(), any());
        verify(notificationService, times(1)).emitSharedModificationsUpdated(any(), any(), anyList());
        verify(notificationService).emitSharedModificationsUpdated(studyUuid, nodeUuid, List.of(modificationUuid));
    }

    @Test
    void testNoSharedCompositeUpdated() {
        consumeSharedElementUpdate.accept(sharedElementUpdateMessage(List.of(), List.of()));

        verify(networkModificationTreeService, never()).invalidateNodeTree(any(), any());
        verifyNoMoreInteractions(networkModificationRestService, networkModificationTreeService);
    }

    private static ReferenceAttributes createStudyNodeReference(UUID modificationUuid, UUID nodeUuid) {
        // STUDY_NODE: rootContainerId = studyId, containerId = nodeId
        return ReferenceAttributes.createReferenceAttributes(modificationUuid, UUID.randomUUID(), nodeUuid, STUDY_NODE);
    }

    private static ReferenceAttributes createCompositeReference(UUID modificationUuid, UUID nodeUuid) {
        // STUDY_NODE_NETWORK_MODIFICATION: rootContainerId = nodeId, containerId = parentCompositeId
        return ReferenceAttributes.createReferenceAttributes(modificationUuid, nodeUuid, UUID.randomUUID(), STUDY_NODE_NETWORK_MODIFICATION);
    }

    private static Message<Map<ReferenceAttributes.ReferenceType, List<ReferenceAttributes>>> sharedElementUpdateMessage(
            List<ReferenceAttributes> studyNodeReferences, List<ReferenceAttributes> networkModificationReferences) {
        Map<ReferenceAttributes.ReferenceType, List<ReferenceAttributes>> referencesByType = new EnumMap<>(ReferenceAttributes.ReferenceType.class);
        if (!studyNodeReferences.isEmpty()) {
            referencesByType.put(STUDY_NODE, studyNodeReferences);
        }
        if (!networkModificationReferences.isEmpty()) {
            referencesByType.put(STUDY_NODE_NETWORK_MODIFICATION, networkModificationReferences);
        }
        return MessageBuilder.withPayload(referencesByType).build();
    }
}
