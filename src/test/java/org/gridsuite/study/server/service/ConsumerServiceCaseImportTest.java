/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.impl.LongStringHelper;
import org.gridsuite.study.server.dto.UserProfileInfos;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.caseimport.CaseImportReceiver;
import org.gridsuite.study.server.dto.computation.ComputationParameterUUIDs;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.service.common.ComputationParametersService;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.loadflow.LoadFlowService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.junit.jupiter.api.Test;
import org.springframework.integration.support.MessageBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.HEADER_RECEIVER;
import static org.mockito.Mockito.*;

class ConsumerServiceCaseImportTest {
    @Test
    void caseImportSuccessSetsLoadFlowParametersAndInitializesModifications() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        StudyService studyService = mock(StudyService.class);
        CaseService caseService = mock(CaseService.class);
        LoadFlowRestService loadFlowRestService = mock(LoadFlowRestService.class);
        ComputationParametersService computationParametersService = mock(ComputationParametersService.class);
        StudyConfigService studyConfigService = mock(StudyConfigService.class);
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        NetworkModificationService networkModificationService = mock(NetworkModificationService.class);
        String userId = "user";
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        UUID caseUuid = UUID.randomUUID();
        UUID loadFlowParametersUuid = UUID.randomUUID();
        UUID duplicatedLoadFlowParametersUuid = UUID.randomUUID();
        List<ModificationInfo> modifications = List.of(new ModificationInfo(UUID.randomUUID(), "a".repeat(1100), true));
        CaseImportReceiver receiver = new CaseImportReceiver(studyUuid, rootNetworkUuid, caseUuid, null, null,
            userId, System.nanoTime(), CaseImportAction.STUDY_CREATION, loadFlowParametersUuid, modifications);
        when(studyService.getUserProfile(userId)).thenReturn(UserProfileInfos.builder().build());
        when(computationParametersService.createDefaultComputationParameters(eq(userId), any(), any()))
            .thenReturn(ComputationParameterUUIDs.builder().build());
        when(loadFlowRestService.duplicateParameters(loadFlowParametersUuid)).thenReturn(duplicatedLoadFlowParametersUuid);
        ConsumerService consumerService = new ConsumerService(objectMapper, mock(NotificationService.class), studyService,
            caseService, loadFlowRestService, mock(NetworkModificationTreeService.class), studyConfigService,
            mock(RootNetworkNodeInfoService.class), mock(RootNetworkService.class), mock(DirectoryService.class),
            computationParametersService, mock(UserAdminService.class), mock(LoadFlowService.class),
            mock(NodeActivityRunnerService.class), workspaceService, networkModificationService,
            mock(StudyRootNetworkService.class));

        String encodedReceiver = URLEncoder.encode(objectMapper.writeValueAsString(receiver), StandardCharsets.UTF_8);
        consumerService.consumeCaseImportSucceeded().accept(MessageBuilder.withPayload("")
            .setHeader(HEADER_RECEIVER, LongStringHelper.asLongString(encodedReceiver.getBytes(StandardCharsets.UTF_8)))
            .setHeader("networkUuid", UUID.randomUUID().toString())
            .setHeader("networkId", "network")
            .setHeader("caseFormat", "UCTE")
            .setHeader("caseName", "case")
            .build());

        verify(loadFlowRestService).duplicateParameters(loadFlowParametersUuid);
        verify(studyService).setLoadFlowParametersUuid(studyUuid, duplicatedLoadFlowParametersUuid);
        verify(networkModificationService).initializeStudyModifications(studyUuid, modifications, userId);
        verify(caseService).disableCaseExpiration(caseUuid);
    }
}
