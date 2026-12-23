/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.networkmodification;

import org.gridsuite.study.server.dto.modification.ModificationApplicationContext;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import org.gridsuite.study.server.dto.modification.NetworkModificationsResult;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeEntity;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.service.DirectoryService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.util.Pair;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NetworkModificationInitializationTest {
    private static final String USER_ID = "userId";

    @Mock
    private NetworkModificationTreeService networkModificationTreeService;
    @Mock
    private RootNetworkService rootNetworkService;
    @Mock
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;
    @Mock
    private NetworkModificationRestService networkModificationRestService;

    @Test
    void initializeStudyModificationsCopiesAndUpdatesEachModification() {
        NetworkModificationService service = new NetworkModificationService(networkModificationTreeService, rootNetworkService,
            rootNetworkNodeInfoService, networkModificationRestService, mock(NotificationService.class), mock(DirectoryService.class),
            mock(NodeActivityRunnerService.class));
        UUID studyUuid = UUID.randomUUID();
        UUID rootNodeUuid = UUID.randomUUID();
        UUID childNodeUuid = UUID.randomUUID();
        UUID groupUuid = UUID.randomUUID();
        UUID networkUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        UUID sourceFirst = UUID.randomUUID();
        UUID sourceSecond = UUID.randomUUID();
        UUID copiedFirst = UUID.randomUUID();
        UUID copiedSecond = UUID.randomUUID();
        List<ModificationInfo> infos = List.of(
            new ModificationInfo(sourceFirst, "first description", true),
            new ModificationInfo(sourceSecond, "second description", false));
        RootNetworkEntity rootNetwork = RootNetworkEntity.builder().id(rootNetworkUuid).networkUuid(networkUuid).build();
        ModificationApplicationContext context = new ModificationApplicationContext(networkUuid, "variant", null, null, null);
        NodeEntity firstChild = mock(NodeEntity.class);
        when(firstChild.getIdNode()).thenReturn(childNodeUuid);

        when(networkModificationTreeService.getStudyRootNodeUuid(studyUuid)).thenReturn(rootNodeUuid);
        when(networkModificationTreeService.getChildren(rootNodeUuid)).thenReturn(List.of(firstChild));
        when(networkModificationTreeService.getModificationGroupUuid(childNodeUuid)).thenReturn(groupUuid);
        when(rootNetworkService.getStudyRootNetworks(studyUuid)).thenReturn(List.of(rootNetwork));
        when(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkUuid, childNodeUuid, networkUuid)).thenReturn(context);
        when(networkModificationRestService.duplicateModifications(eq(groupUuid), any(Pair.class), eq(USER_ID)))
            .thenReturn(new NetworkModificationsResult(List.of(copiedFirst, copiedSecond), List.of(Optional.empty(), Optional.empty())));

        service.initializeStudyModifications(studyUuid, infos, USER_ID);

        verify(networkModificationTreeService).getChildren(rootNodeUuid);
        verify(networkModificationTreeService).getModificationGroupUuid(childNodeUuid);
        verify(rootNetworkNodeInfoService).getNetworkModificationApplicationContext(rootNetworkUuid, childNodeUuid, networkUuid);
        verify(networkModificationRestService).duplicateModifications(eq(groupUuid), argThat(pair ->
            pair.getFirst().equals(List.of(sourceFirst, sourceSecond)) && pair.getSecond().equals(List.of(context))), eq(USER_ID));
        verify(networkModificationRestService).updateNetworkModificationDescription(copiedFirst, "first description", USER_ID);
        verify(networkModificationRestService).updateModificationsActivation(List.of(copiedFirst), true, USER_ID);
        verify(networkModificationRestService).updateNetworkModificationDescription(copiedSecond, "second description", USER_ID);
        verify(networkModificationRestService).updateModificationsActivation(List.of(copiedSecond), false, USER_ID);
    }

    @Test
    void initializeStudyModificationsDoesNothingForEmptyList() {
        NetworkModificationService service = new NetworkModificationService(networkModificationTreeService, rootNetworkService,
            rootNetworkNodeInfoService, networkModificationRestService, mock(NotificationService.class), mock(DirectoryService.class),
            mock(NodeActivityRunnerService.class));

        service.initializeStudyModifications(UUID.randomUUID(), List.of(), USER_ID);

        verifyNoInteractions(networkModificationTreeService, rootNetworkService, rootNetworkNodeInfoService, networkModificationRestService);
    }
}
