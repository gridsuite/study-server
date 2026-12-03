/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller;

import org.gridsuite.study.server.dto.InvalidateNodeTreeParameters;
import org.gridsuite.study.server.nodeactivity.NetworkModificationActivityRunnerService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ExtendWith(MockitoExtension.class)
@WithMockUser(username = "userId")
class StudyControllerTest {

    private static final String BASE_URL = "/v1";
    private static final String USER_ID = "userId";
    private static final String MODIFICATIONS = "[{\"type\":\"LOAD_CREATION\"},{\"type\":\"GENERATOR_CREATION\"}]";

    @Mock
    private StudyService studyService;

    @Mock
    private NetworkModificationTreeService networkModificationTreeService;

    @Mock
    private NetworkModificationActivityRunnerService networkModificationActivityRunnerService;

    @Mock
    private NetworkModificationService networkModificationService;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        StudyController controller = new StudyController(studyService, null, networkModificationTreeService, null, null, null, null, null,
            null, networkModificationActivityRunnerService, null, null, null, networkModificationService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void testCreateNetworkModifications() throws Exception {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        doAnswer(invocation -> {
            invocation.getArgument(3, Runnable.class).run();
            return null;
        }).when(networkModificationActivityRunnerService).runWith(any(UUID.class), any(UUID.class), anyString(), any(Runnable.class));

        mockMvc.perform(post(BASE_URL + "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/multiple", studyUuid, nodeUuid)
                .content(MODIFICATIONS)
                .contentType(MediaType.APPLICATION_JSON)
                .param("composite", "true"))
            .andExpect(status().isOk())
            .andExpect(content().string(""));

        verify(studyService).assertIsNodeNotReadOnly(nodeUuid);
        verify(networkModificationActivityRunnerService).runWith(eq(studyUuid), eq(nodeUuid), eq(USER_ID), any(Runnable.class));
        verify(networkModificationTreeService).invalidateNodeTreeWithLF(studyUuid, nodeUuid, InvalidateNodeTreeParameters.ComputationsInvalidationMode.ALL);
        verify(networkModificationService).createNetworkModifications(studyUuid, nodeUuid, MODIFICATIONS, USER_ID, true);
    }
}
