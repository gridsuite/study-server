/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server;

import org.gridsuite.study.server.dto.ModificationReference;
import org.gridsuite.study.server.dto.ReferenceAttributes;
import org.gridsuite.study.server.dto.ReferenceAttributes.ReferenceType;
import org.gridsuite.study.server.dto.modification.ModificationApplicationContext;
import org.gridsuite.study.server.dto.modification.ModificationMoveInfos;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.DirectoryService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.gridsuite.study.server.utils.TestUtils;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * @author Slimane amar <slimane.amar at rte-france.com>
 */
@SpringBootTest
@DisableElasticsearch
class NetworkModificationReferencingInfosUpdateTest {
    @Autowired
    private StudyRepository studyRepository;
    @MockitoBean
    private NetworkModificationTreeService networkModificationTreeService;
    @MockitoBean
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;
    @MockitoBean
    private NetworkModificationRestService networkModificationRestService;
    @MockitoBean
    private DirectoryService directoryService;
    @MockitoBean
    NotificationService notificationService;
    @MockitoSpyBean
    private NetworkModificationService networkModificationService;

    private final UUID node1Uuid = UUID.randomUUID();
    private final UUID node2Uuid = UUID.randomUUID();
    private final UUID group1Uuid = UUID.randomUUID();
    private final UUID group2Uuid = UUID.randomUUID();
    private final UUID composite1Uuid = UUID.randomUUID();
    private final UUID composite2Uuid = UUID.randomUUID();
    private final UUID sharedModificationUuid = UUID.randomUUID();
    private final UUID modificationReferenceToMoveUuid = UUID.randomUUID();

    private final ModificationReference modificationReference = new ModificationReference(modificationReferenceToMoveUuid, sharedModificationUuid, composite1Uuid);

    private UUID studyUuid;

    @BeforeEach
    void setup() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(UUID.randomUUID(), UUID.randomUUID(), "caseName", "caseFormat", UUID.randomUUID());
        studyEntity = studyRepository.save(studyEntity);
        studyUuid = studyEntity.getId();

        when(networkModificationTreeService.getStudyUuidForNodeId(any(UUID.class))).thenReturn(studyUuid);
        when(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(any(UUID.class), any(UUID.class), any(UUID.class)))
            .thenReturn(new ModificationApplicationContext(UUID.randomUUID(), "variantId", UUID.randomUUID(), UUID.randomUUID(), "networkRootTag"));

        when(networkModificationRestService.getModificationReferences(List.of(modificationReferenceToMoveUuid))).thenReturn(List.of(modificationReference));

        when(networkModificationTreeService.getModificationGroupUuid(node1Uuid)).thenReturn(group1Uuid);
        when(networkModificationTreeService.getModificationGroupUuid(node2Uuid)).thenReturn(group2Uuid);
    }

    @AfterEach
    void tearDown() {
        studyRepository.deleteAll();
    }

    @Test
    void testMoveNetworkModification() {
        // Composite1 -> composite2
        ReferenceAttributes referenceAttributesExpected =
            ReferenceAttributes.createReferenceAttributes(modificationReferenceToMoveUuid, node1Uuid, composite2Uuid, ReferenceType.STUDY_NODE_NETWORK_MODIFICATION);
        testMoveNetworkModification(node1Uuid, node1Uuid, composite1Uuid, composite2Uuid, referenceAttributesExpected);

        // Group (node1) -> composite2
        referenceAttributesExpected =
            ReferenceAttributes.createReferenceAttributes(modificationReferenceToMoveUuid, node1Uuid, composite2Uuid, ReferenceType.STUDY_NODE_NETWORK_MODIFICATION);
        testMoveNetworkModification(node1Uuid, node1Uuid, null, composite2Uuid, referenceAttributesExpected);

        // Composite1 -> Group (node1)
        referenceAttributesExpected = ReferenceAttributes.createReferenceAttributes(modificationReferenceToMoveUuid, studyUuid, node1Uuid, ReferenceType.STUDY_NODE);
        testMoveNetworkModification(node1Uuid, node1Uuid, composite1Uuid, null, referenceAttributesExpected);

        // Group (node1) -> Group (node2)
        referenceAttributesExpected = ReferenceAttributes.createReferenceAttributes(modificationReferenceToMoveUuid, studyUuid, node2Uuid, ReferenceType.STUDY_NODE);
        testMoveNetworkModification(node1Uuid, node2Uuid, null, null, referenceAttributesExpected);
    }

    @Test
    void testMoveSeveralNetworkModificationsReferencingSameElement() {
        final String userId = "userId";
        UUID otherSharedModificationUuid = UUID.randomUUID();
        UUID toCompositeReferenceUuid = UUID.randomUUID();
        UUID toGroupReferenceUuid = UUID.randomUUID();
        UUID reorderedReferenceUuid = UUID.randomUUID();
        UUID otherReferenceUuid = UUID.randomUUID();
        List<UUID> movedModificationUuids = List.of(toCompositeReferenceUuid, toGroupReferenceUuid, reorderedReferenceUuid, otherReferenceUuid);
        when(networkModificationRestService.getModificationReferences(movedModificationUuids)).thenReturn(List.of(
            new ModificationReference(toCompositeReferenceUuid, sharedModificationUuid, null),
            new ModificationReference(toGroupReferenceUuid, sharedModificationUuid, composite1Uuid),
            new ModificationReference(reorderedReferenceUuid, sharedModificationUuid, composite1Uuid),
            new ModificationReference(otherReferenceUuid, otherSharedModificationUuid, null)));
        reset(directoryService);

        List<ModificationMoveInfos> moves = List.of(
            new ModificationMoveInfos(toCompositeReferenceUuid, null, composite2Uuid, null),
            new ModificationMoveInfos(toGroupReferenceUuid, composite1Uuid, null, null),
            new ModificationMoveInfos(reorderedReferenceUuid, composite1Uuid, composite1Uuid, null),
            new ModificationMoveInfos(otherReferenceUuid, null, composite2Uuid, null));
        networkModificationService.moveNetworkModifications(studyUuid, node1Uuid, node1Uuid, moves, false, userId);

        ArgumentCaptor<Map<UUID, List<ReferenceAttributes>>> referencesAttributesCaptor = ArgumentCaptor.forClass(Map.class);
        verify(directoryService, times(1)).updateSharingLinks(referencesAttributesCaptor.capture(), anyString());
        assertThat(referencesAttributesCaptor.getValue())
            .usingRecursiveComparison()
            .isEqualTo(Map.of(
                sharedModificationUuid, List.of(
                    ReferenceAttributes.createReferenceAttributes(toCompositeReferenceUuid, node1Uuid, composite2Uuid, ReferenceType.STUDY_NODE_NETWORK_MODIFICATION),
                    ReferenceAttributes.createReferenceAttributes(toGroupReferenceUuid, studyUuid, node1Uuid, ReferenceType.STUDY_NODE)),
                otherSharedModificationUuid, List.of(
                    ReferenceAttributes.createReferenceAttributes(otherReferenceUuid, node1Uuid, composite2Uuid, ReferenceType.STUDY_NODE_NETWORK_MODIFICATION))));
    }

    @Test
    void testReorderNetworkModificationDoesNotUpdateReferences() {
        reset(directoryService);

        ModificationMoveInfos modificationMoveInfos = new ModificationMoveInfos(modificationReferenceToMoveUuid, composite1Uuid, composite1Uuid, null);
        networkModificationService.moveNetworkModifications(studyUuid, node1Uuid, node1Uuid, List.of(modificationMoveInfos), false, "userId");

        verify(directoryService, never()).updateSharingLinks(any(Map.class), anyString());
    }

    private void testMoveNetworkModification(UUID originNodeUuid, UUID targetNodeUuid, UUID sourceCompositeUuid,
                                             UUID targetCompositeUuid, ReferenceAttributes referenceAttributesExpected) {
        final String userId = "userId";
        boolean isTargetInDifferentNodeTree = false;
        reset(directoryService);

        ModificationMoveInfos modificationMoveInfos = new ModificationMoveInfos(modificationReferenceToMoveUuid, sourceCompositeUuid, targetCompositeUuid, null);
        networkModificationService.moveNetworkModifications(studyUuid, originNodeUuid, targetNodeUuid, List.of(modificationMoveInfos), isTargetInDifferentNodeTree, userId);

        ArgumentCaptor<Map<UUID, List<ReferenceAttributes>>> referencesAttributesCaptor = ArgumentCaptor.forClass(Map.class);
        verify(directoryService, times(1)).updateSharingLinks(referencesAttributesCaptor.capture(), anyString());

        assertNotNull(referencesAttributesCaptor.getValue());
        assertThat(referencesAttributesCaptor.getValue())
            .usingRecursiveComparison()
            .isEqualTo(Map.of(sharedModificationUuid, List.of(referenceAttributesExpected)));
    }
}
