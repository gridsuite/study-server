/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server;

import org.gridsuite.study.server.dto.BasicStudyInfos;
import org.gridsuite.study.server.dto.ComputationType;
import org.gridsuite.study.server.dto.ModificationReference;
import org.gridsuite.study.server.dto.QuotaState;
import org.gridsuite.study.server.dto.QuotaType;
import org.gridsuite.study.server.dto.StudyInitialization;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.networkmodificationtree.dto.BuildStatus;
import org.gridsuite.study.server.networkmodificationtree.dto.NodeBuildStatus;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeEntity;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeType;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.notification.dto.AlertLevel;
import org.gridsuite.study.server.notification.dto.StudyAlert;
import org.gridsuite.study.server.repository.StudyCreationRequestEntity;
import org.gridsuite.study.server.repository.StudyCreationRequestRepository;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.repository.networkmodificationtree.NodeRepository;
import org.gridsuite.study.server.service.*;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.MAX_ELEMENTS_EXCEEDED;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.MAX_OPERATION_TYPE_EXCEEDED;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.STUDY_ALREADY_EXISTS;
import static org.gridsuite.study.server.nodeactivity.NodeActivityType.UNSHARE_MODIFICATIONS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@SpringBootTest
@DisableElasticsearch
@ContextConfigurationWithTestChannel
class StudyServiceTest {
    @Autowired
    private NodeRepository nodeRepository;
    @Autowired
    private StudyService studyService;
    @Autowired
    private StudyRepository studyRepository;
    @Autowired
    private StudyCreationRequestRepository studyCreationRequestRepository;
    @MockitoSpyBean
    private CaseService caseService;
    @MockitoSpyBean
    private NetworkConversionService networkConversionService;
    @Autowired
    private StudyRootNetworkService rootNetworkStudyService;
    @Autowired
    private NetworkModificationService networkModificationService;
    @MockitoBean
    private UserAdminService userAdminService;
    @MockitoBean
    private DirectoryService directoryService;
    @MockitoSpyBean
    private NetworkModificationTreeService networkModificationTreeService;
    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;
    @MockitoBean
    private NotificationService notificationService;
    @MockitoBean
    private RootNetworkService rootNetworkService;
    @MockitoBean
    private NodeActivityRunnerService nodeActivityRunnerService;

    @AfterEach
    void resetOperationQuotasFlag() {
        // restore the test-profile default (study.enable-operation-quotas=false) so no state leaks between tests
        ReflectionTestUtils.setField(studyService, "shouldCheckOperationQuotas", false);
    }

    @Test
    void testAssertStudyDoesNotExist() {
        UUID studyUuid = UUID.randomUUID();

        assertDoesNotThrow(() -> studyService.assertStudyDoesNotExist(studyUuid));

        studyRepository.save(StudyEntity.builder().id(studyUuid).build());
        StudyException studyException = assertThrows(StudyException.class, () -> studyService.assertStudyDoesNotExist(studyUuid));
        assertEquals(STUDY_ALREADY_EXISTS, studyException.getBusinessErrorCode());

        UUID creationRequestUuid = UUID.randomUUID();
        studyCreationRequestRepository.save(new StudyCreationRequestEntity(creationRequestUuid, "study"));
        StudyException creationRequestException = assertThrows(StudyException.class,
                () -> studyService.assertStudyDoesNotExist(creationRequestUuid));
        assertEquals(STUDY_ALREADY_EXISTS, creationRequestException.getBusinessErrorCode());
    }

    @Test
    void testDeleteStudyAfterCreationFailure() {
        UUID studyUuid = UUID.randomUUID();
        String userId = "userId";
        studyCreationRequestRepository.save(new StudyCreationRequestEntity(studyUuid, "study"));

        studyService.deleteStudyAfterCreationFailure(studyUuid, userId);

        assertFalse(studyCreationRequestRepository.existsById(studyUuid));
        assertFalse(studyRepository.existsById(studyUuid));
    }

    @Test
    void testBuildFirstLevelChildren() {
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        String userId = "userId";

        NodeEntity rootNode = nodeRepository.save(new NodeEntity(null, null, NodeType.ROOT, null, false, null, List.of()));
        NodeEntity node1 = nodeRepository.save(new NodeEntity(null, rootNode, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node2 = nodeRepository.save(new NodeEntity(null, node1, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node3 = nodeRepository.save(new NodeEntity(null, node1, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node4 = nodeRepository.save(new NodeEntity(null, node3, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        /*
                    root
                     |
                     N1
                   ------
                   |    |
                   N2   N3
                        |
                        N4
         */

        // quota not reached, all first level children of N1 will be built
        doNothing().when(networkModificationTreeService).buildNode(any(UUID.class), any(UUID.class), any(UUID.class), eq(userId), isNull());
        doReturn(Map.of(QuotaType.BUILD, new QuotaState(0, 10))).when(userAdminService).getUserQuotaState(userId);
        doReturn(0L).when(networkModificationTreeService).countBuiltNodes(studyUuid, rootNetworkUuid);

        mockNodeBuild(node2.getIdNode(), rootNetworkUuid);
        mockNodeBuild(node3.getIdNode(), rootNetworkUuid);

        networkModificationService.buildNodes(studyUuid,
            studyService.getFirstLevelChildrenToBuild(studyUuid, node1.getIdNode(), rootNetworkUuid, userId),
            rootNetworkUuid, userId);

        verify(networkModificationTreeService, times(1)).buildNode(eq(studyUuid), eq(node2.getIdNode()), eq(rootNetworkUuid), any(), eq(null));
        verify(networkModificationTreeService, times(1)).buildNode(eq(studyUuid), eq(node3.getIdNode()), eq(rootNetworkUuid), any(), eq(null));
        // check n4 has actually not been built
        verify(networkModificationTreeService, times(0)).buildNode(eq(studyUuid), eq(node4.getIdNode()), eq(rootNetworkUuid), any(), eq(null));

        // 1 to check how many children will be built, then 1 for each built children
        verify(userAdminService, times(1)).getUserQuotaState(userId);
        verify(networkModificationTreeService, times(1)).countBuiltNodes(studyUuid, rootNetworkUuid);
    }

    @Test
    void testCreateStudyWithLoadflowParametersAndModifications() {
        UUID caseUuid = UUID.randomUUID();
        UUID duplicatedCaseUuid = UUID.randomUUID();
        UUID studyUuid = UUID.randomUUID();
        UUID loadflowParametersUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();
        String userId = "userId";
        List<ModificationInfo> modificationInfos = List.of(new ModificationInfo(modificationUuid, "description", true));

        doReturn(duplicatedCaseUuid).when(caseService).duplicateCase(caseUuid, true);
        doNothing().when(networkConversionService).persistNetwork(any(), eq(studyUuid), eq(NetworkModificationTreeService.FIRST_VARIANT_ID),
            eq(userId), any(), eq(Map.of()), eq(CaseImportAction.STUDY_CREATION));

        BasicStudyInfos result = studyService.createStudy(caseUuid, userId, studyUuid, Map.of(), true, "UCTE", "",
            new StudyInitialization(loadflowParametersUuid, modificationInfos));

        assertEquals(studyUuid, result.getId());
        verify(caseService).duplicateCase(caseUuid, true);
        verify(networkConversionService).persistNetwork(argThat(infos -> infos.getCaseInfos().getCaseUuid().equals(duplicatedCaseUuid)
                && infos.getCaseInfos().getCaseFormat().equals("UCTE")), eq(studyUuid), eq(NetworkModificationTreeService.FIRST_VARIANT_ID),
            eq(userId), any(), eq(Map.of()), eq(CaseImportAction.STUDY_CREATION));
        StudyInitialization persistedInitialization = studyService.getStudyInitialization(studyUuid);
        assertEquals(loadflowParametersUuid, persistedInitialization.loadflowParametersUuid());
        assertEquals(modificationInfos, persistedInitialization.modificationInfos());
    }

    @Test
    void testBuildFirstLevelChildrenWithQuotaAlreadyReached() {
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        String userId = "userId";

        NodeEntity rootNode = nodeRepository.save(new NodeEntity(null, null, NodeType.ROOT, null, false, null, List.of()));
        NodeEntity node1 = nodeRepository.save(new NodeEntity(null, rootNode, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node2 = nodeRepository.save(new NodeEntity(null, node1, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node3 = nodeRepository.save(new NodeEntity(null, node1, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node4 = nodeRepository.save(new NodeEntity(null, node3, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        /*
                    root
                     |
                     N1
                   ------
                   |    |
                   N2   N3
                        |
                        N4
         */

        // quota already reached, nothing will be built
        doReturn(Map.of(QuotaType.BUILD, new QuotaState(0, 10))).when(userAdminService).getUserQuotaState(userId);
        doReturn(10L).when(networkModificationTreeService).countBuiltNodes(studyUuid, rootNetworkUuid);

        networkModificationService.buildNodes(studyUuid,
            studyService.getFirstLevelChildrenToBuild(studyUuid, node1.getIdNode(), rootNetworkUuid, userId),
            rootNetworkUuid, userId);

        verify(networkModificationRestService, times(0)).buildNode(eq(node2.getIdNode()), eq(rootNetworkUuid), any(), eq(null));
        verify(networkModificationRestService, times(0)).buildNode(eq(node3.getIdNode()), eq(rootNetworkUuid), any(), eq(null));
        verify(networkModificationRestService, times(0)).buildNode(eq(node4.getIdNode()), eq(rootNetworkUuid), any(), eq(null));

        verify(userAdminService, times(1)).getUserQuotaState(userId);
        verify(networkModificationTreeService, times(1)).countBuiltNodes(studyUuid, rootNetworkUuid);
    }

    @Test
    void testBuildFirstLevelChildrenWithQuotaReached() {
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        String userId = "userId";

        NodeEntity rootNode = nodeRepository.save(new NodeEntity(null, null, NodeType.ROOT, null, false, null, List.of()));
        NodeEntity node1 = nodeRepository.save(new NodeEntity(null, rootNode, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node2 = nodeRepository.save(new NodeEntity(null, node1, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node3 = nodeRepository.save(new NodeEntity(null, node1, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        NodeEntity node4 = nodeRepository.save(new NodeEntity(null, node3, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()));
        /*
                    root
                     |
                     N1
                   ------
                   |    |
                   N2   N3
                        |
                        N4
         */

        // quota will be reached, only one child will be built
        doNothing().when(networkModificationTreeService).buildNode(any(UUID.class), any(UUID.class), any(UUID.class), eq(userId), isNull());
        doReturn(Map.of(QuotaType.BUILD, new QuotaState(0, 10))).when(userAdminService).getUserQuotaState(userId);
        doReturn(9L).when(networkModificationTreeService).countBuiltNodes(studyUuid, rootNetworkUuid);

        mockNodeBuild(node2.getIdNode(), rootNetworkUuid);

        networkModificationService.buildNodes(studyUuid,
            studyService.getFirstLevelChildrenToBuild(studyUuid, node1.getIdNode(), rootNetworkUuid, userId),
            rootNetworkUuid, userId);

        verify(networkModificationTreeService, times(1)).buildNode(eq(studyUuid), eq(node2.getIdNode()), eq(rootNetworkUuid), any(), eq(null));
        verify(networkModificationTreeService, times(0)).buildNode(eq(studyUuid), eq(node3.getIdNode()), eq(rootNetworkUuid), any(), eq(null));
        verify(networkModificationTreeService, times(0)).buildNode(eq(studyUuid), eq(node4.getIdNode()), eq(rootNetworkUuid), any(), eq(null));

        // 1 to check how many children will be built, then 1 for each built children
        verify(userAdminService, times(1)).getUserQuotaState(userId);
        verify(networkModificationTreeService, times(1)).countBuiltNodes(studyUuid, rootNetworkUuid);
    }

    @Test
    void testConsumeQuotaReturnsNullAndSkipsRemoteCallWhenQuotasCheckDisabled() {
        String userId = "userId";
        ReflectionTestUtils.setField(studyService, "shouldCheckOperationQuotas", false);

        assertNull(studyService.consumeQuota(ComputationType.SHORT_CIRCUIT, userId));

        verify(userAdminService, never()).consumeQuota(eq(userId), any());
    }

    @Test
    void testConsumeQuotaReturnsQuotaIdWhenUnderQuota() {
        String userId = "userId";
        ReflectionTestUtils.setField(studyService, "shouldCheckOperationQuotas", true);

        UUID quotaId = UUID.randomUUID();
        doReturn(quotaId).when(userAdminService).consumeQuota(userId, QuotaType.SHORT_CIRCUIT);

        assertEquals(quotaId, studyService.consumeQuota(ComputationType.SHORT_CIRCUIT, userId));
    }

    @Test
    void testConsumeQuotaPropagatesStudyExceptionWhenQuotaExhausted() {
        String userId = "userId";
        ReflectionTestUtils.setField(studyService, "shouldCheckOperationQuotas", true);

        doThrow(new StudyException(MAX_OPERATION_TYPE_EXCEEDED, "Max number of SHORT_CIRCUIT already reached"))
                .when(userAdminService).consumeQuota(userId, QuotaType.SHORT_CIRCUIT);

        StudyException exception = assertThrows(StudyException.class,
                () -> studyService.consumeQuota(ComputationType.SHORT_CIRCUIT, userId));

        assertEquals(MAX_OPERATION_TYPE_EXCEEDED, exception.getBusinessErrorCode());
    }

    @Test
    void testReleaseQuotaOnFailureIsNoOpWhenQuotaIdIsNull() {
        studyService.releaseQuotaOnFailure("userId", null);

        verify(userAdminService, never()).releaseFailedQuotaId(anyString(), any());
    }

    @Test
    void testReleaseQuotaOnFailureCallsRemoteRelease() {
        UUID quotaId = UUID.randomUUID();
        studyService.releaseQuotaOnFailure("userId", quotaId);

        verify(userAdminService, times(1)).releaseFailedQuotaId("userId", quotaId);
    }

    @Test
    void testGetOperationQuotaStatusReflectsConfiguredFlag() {
        ReflectionTestUtils.setField(studyService, "shouldCheckOperationQuotas", true);
        assertTrue(studyService.getOperationQuotaStatus());

        ReflectionTestUtils.setField(studyService, "shouldCheckOperationQuotas", false);
        assertFalse(studyService.getOperationQuotaStatus());
    }

    private void mockNodeBuild(UUID nodeUuid, UUID rootNetworkUuid) {
        doReturn(NodeBuildStatus.from(BuildStatus.NOT_BUILT)).when(networkModificationTreeService).getNodeBuildStatus(nodeUuid, rootNetworkUuid);
    }

    @Test
    void testUnshareModificationReference() {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();
        String userId = "userId";

        networkModificationService.unshareModificationReferences(studyUuid, Map.of(nodeUuid, List.of(modificationUuid)), userId);

        // the reference is replaced remotely by a copy of the shared composite, then the front is notified
        verify(networkModificationRestService, times(1)).unshareModificationReferences(List.of(modificationUuid), userId);
        verify(notificationService, times(1)).emitModificationsUpdated(studyUuid, nodeUuid, List.of(modificationUuid));
    }

    @Test
    void testUnshareAllReferencesInStudy() {
        UUID studyUuid = UUID.randomUUID();
        String userId = "userId";

        doReturn(List.of()).when(networkModificationTreeService).getAllNotStashedNetworkModificationNodes(studyUuid);

        networkModificationService.unshareAllReferencesInStudy(studyUuid, userId);

        verify(networkModificationTreeService, times(1)).getAllNotStashedNetworkModificationNodes(studyUuid);
        verify(nodeActivityRunnerService, never()).runWith(any(), any(), any(), (Runnable) any());
        verify(networkModificationRestService, never()).unshareModificationReferences(any(), any());
        verify(notificationService, never()).emitModificationsUpdated(any(), any(), any());
    }

    @Test
    void testUnshareAllReferencesInStudyWithReferences() {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();
        String userId = "userId";

        UUID nodeWithoutReferenceUuid = UUID.randomUUID();
        doReturn(List.of(
                new NodeEntity(nodeUuid, null, NodeType.NETWORK_MODIFICATION, null, false, null, List.of()),
                new NodeEntity(nodeWithoutReferenceUuid, null, NodeType.NETWORK_MODIFICATION, null, false, null, List.of())
        )).when(networkModificationTreeService).getAllNotStashedNetworkModificationNodes(studyUuid);

        UUID groupUuid = UUID.randomUUID();
        doReturn(groupUuid).when(networkModificationTreeService).getModificationGroupUuid(nodeUuid);
        UUID groupWithoutReferenceUuid = UUID.randomUUID();
        doReturn(groupWithoutReferenceUuid).when(networkModificationTreeService).getModificationGroupUuid(nodeWithoutReferenceUuid);
        doReturn(List.of()).when(networkModificationRestService).getModificationReferences(groupWithoutReferenceUuid);

        ModificationReference modificationReference = new ModificationReference(modificationUuid, UUID.randomUUID(), null);
        doReturn(List.of(modificationReference)).when(networkModificationRestService).getModificationReferences(groupUuid);

        // Mock nodeActivityRunnerService to bypass database checks
        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(3);
            runnable.run();
            return null;
        }).when(nodeActivityRunnerService).runWith(any(), any(), any(), (Runnable) any());

        networkModificationService.unshareAllReferencesInStudy(studyUuid, userId);

        verify(networkModificationTreeService, times(1)).getAllNotStashedNetworkModificationNodes(studyUuid);
        verify(networkModificationTreeService, times(1)).getModificationGroupUuid(nodeUuid);
        verify(networkModificationRestService, times(1)).getModificationReferences(groupUuid);
        // only the node having references is held by the activity
        verify(nodeActivityRunnerService, times(1)).runWith(eq(UNSHARE_MODIFICATIONS), eq(studyUuid), eq(List.of(nodeUuid)), (Runnable) any());
        verify(networkModificationRestService, times(1)).unshareModificationReferences(List.of(modificationUuid), userId);
        verify(notificationService, times(1)).emitModificationsUpdated(studyUuid, nodeUuid, List.of(modificationUuid));
        verify(notificationService, never()).emitModificationsUpdated(eq(studyUuid), eq(nodeWithoutReferenceUuid), any());
    }

    @Test
    void testUnshareAllReferencesInNodeWithoutReference() {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID groupUuid = UUID.randomUUID();
        String userId = "userId";

        doReturn(groupUuid).when(networkModificationTreeService).getModificationGroupUuid(nodeUuid);
        doReturn(List.of()).when(networkModificationRestService).getModificationReferences(groupUuid);

        networkModificationService.unshareAllReferencesInNode(studyUuid, nodeUuid, userId);

        verify(networkModificationRestService, times(1)).getModificationReferences(groupUuid);
        verify(nodeActivityRunnerService, never()).runWith(any(), any(), any(), (Runnable) any());
        verify(networkModificationRestService, never()).unshareModificationReferences(any(), any());
        verify(notificationService, never()).emitModificationsUpdated(any(), any(), any());
    }

    @Test
    void testUnshareAllReferencesInNodeWithReferences() {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID groupUuid = UUID.randomUUID();
        UUID modificationUuid1 = UUID.randomUUID();
        UUID modificationUuid2 = UUID.randomUUID();
        String userId = "userId";

        doReturn(groupUuid).when(networkModificationTreeService).getModificationGroupUuid(nodeUuid);
        doReturn(List.of(
                new ModificationReference(modificationUuid1, UUID.randomUUID(), null),
                new ModificationReference(modificationUuid2, UUID.randomUUID(), UUID.randomUUID())
        )).when(networkModificationRestService).getModificationReferences(groupUuid);

        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(3);
            runnable.run();
            return null;
        }).when(nodeActivityRunnerService).runWith(any(), any(), any(), (Runnable) any());

        networkModificationService.unshareAllReferencesInNode(studyUuid, nodeUuid, userId);

        // a single remote call for all the references of the node, nested ones included
        verify(nodeActivityRunnerService, times(1)).runWith(eq(UNSHARE_MODIFICATIONS), eq(studyUuid), eq(List.of(nodeUuid)), (Runnable) any());
        verify(networkModificationRestService, times(1)).unshareModificationReferences(List.of(modificationUuid1, modificationUuid2), userId);
        verify(notificationService, times(1)).emitModificationsUpdated(studyUuid, nodeUuid, List.of(modificationUuid1, modificationUuid2));
    }

    @Test
    void testUnshareModificationReferenceDoesNotNotifyWhenRemoteCallFails() {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID modificationUuid = UUID.randomUUID();
        String userId = "userId";

        doThrow(new RuntimeException("network modification server error"))
                .when(networkModificationRestService).unshareModificationReferences(List.of(modificationUuid), userId);

        assertThrows(RuntimeException.class,
                () -> networkModificationService.unshareModificationReferences(studyUuid, Map.of(nodeUuid, List.of(modificationUuid)), userId));

        verify(notificationService, never()).emitModificationsUpdated(any(), any(), any());
    }

    @Test
    void testAssertCanCreateCase() {
        String userId = "userId";
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(userId, null));
        try {
            // no CASES quota: no check against the directory
            doReturn(Map.of()).when(userAdminService).getUserQuotaState(userId);
            assertDoesNotThrow(() -> rootNetworkStudyService.assertCanCreateCase(studyUuid, nodeUuid, rootNetworkUuid));
            verify(directoryService, never()).getUserCasesCount();
            verify(notificationService, never()).emitStudyAlert(any(), any(), any(), any(), any());

            // quota is still available and under the threshold
            doReturn(Map.of(QuotaType.CASES, new QuotaState(0, 5))).when(userAdminService).getUserQuotaState(userId);
            doReturn(90).when(userAdminService).getCasesAlertThreshold();
            doReturn(3).when(directoryService).getUserCasesCount();
            assertDoesNotThrow(() -> rootNetworkStudyService.assertCanCreateCase(studyUuid, nodeUuid, rootNetworkUuid));
            verify(notificationService, never()).emitStudyAlert(any(), any(), any(), any(), any());

            // usage is over the threshold but no threshold is configured
            doReturn(null).when(userAdminService).getCasesAlertThreshold();
            doReturn(4).when(directoryService).getUserCasesCount();
            assertDoesNotThrow(() -> rootNetworkStudyService.assertCanCreateCase(studyUuid, nodeUuid, rootNetworkUuid));
            verify(notificationService, never()).emitStudyAlert(any(), any(), any(), any(), any());

            // the new case makes the usage reach the threshold ==> alert
            doReturn(90).when(userAdminService).getCasesAlertThreshold();
            assertDoesNotThrow(() -> rootNetworkStudyService.assertCanCreateCase(studyUuid, nodeUuid, rootNetworkUuid));
            verify(notificationService).emitStudyAlert(eq(studyUuid), eq(nodeUuid), eq(rootNetworkUuid), eq(userId),
                eq(new StudyAlert(AlertLevel.WARNING, "CASES_ALERT_THRESHOLD", Map.of("userUsagePercentage", "100", "casesCount", "5"))));

            //quota is reached ==> throw exception
            doReturn(5).when(directoryService).getUserCasesCount();
            StudyException e = assertThrows(StudyException.class, () -> rootNetworkStudyService.assertCanCreateCase(studyUuid, nodeUuid, rootNetworkUuid));
            assertEquals(MAX_ELEMENTS_EXCEEDED, e.getBusinessErrorCode());
            verify(notificationService, times(1)).emitStudyAlert(any(), any(), any(), any(), any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
