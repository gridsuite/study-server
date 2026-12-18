/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.networkmodificationtree.dto.InsertMode;
import org.gridsuite.study.server.networkmodificationtree.dto.NetworkModificationNode;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.repository.networkmodificationtree.NetworkModificationNodeInfoRepository;
import org.gridsuite.study.server.repository.networkmodificationtree.NodeRepository;
import org.gridsuite.study.server.repository.networkmodificationtree.RootNodeInfoRepository;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class NetworkModificationTreeServiceCreateNodeTest {
    @Test
    void createNodeByStudyUuidFailsWhenStudyDoesNotExist() {
        StudyRepository studyRepository = mock(StudyRepository.class);
        NetworkModificationTreeService service = new NetworkModificationTreeService(mock(NodeRepository.class),
            mock(RootNodeInfoRepository.class), mock(NetworkModificationNodeInfoRepository.class),
            mock(NotificationService.class), mock(NetworkModificationRestService.class), mock(NetworkModificationTreeService.class),
            mock(RootNetworkNodeInfoService.class), mock(RootNetworkService.class), mock(NetworkService.class),
            mock(ReportService.class), mock(UserAdminService.class), mock(StudyServerExecutionService.class), studyRepository);
        UUID studyUuid = UUID.randomUUID();
        when(studyRepository.findById(studyUuid)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createNode(studyUuid, UUID.randomUUID(), NetworkModificationNode.builder().build(),
            InsertMode.CHILD, "user"))
            .isInstanceOf(StudyException.class)
            .hasMessageContaining("Study not found");
        verify(studyRepository).findById(studyUuid);
    }
}
