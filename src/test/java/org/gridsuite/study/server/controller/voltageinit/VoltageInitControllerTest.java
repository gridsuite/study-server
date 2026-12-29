/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller.voltageinit;

import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.voltageinit.VoltageInitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class VoltageInitControllerTest {

    private static final String BASE_URL = "/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/voltage-init";

    @Mock
    private StudyService studyService;

    @Mock
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;

    @Mock
    private VoltageInitService voltageInitService;

    @Mock
    private NodeActivityRunnerService nodeActivityRunnerService;

    @Mock
    private NetworkModificationTreeService networkModificationTreeService;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.standaloneSetup(new VoltageInitController(studyService, rootNetworkNodeInfoService,
                voltageInitService, nodeActivityRunnerService, networkModificationTreeService)).build();
    }

    @Test
    void testDownloadDebugFile() throws Exception {
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID resultUuid = UUID.randomUUID();
        String debugFile = "{\"debug\":true}";
        when(voltageInitService.downloadDebugFile(resultUuid))
                .thenReturn(ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                        .body(new ByteArrayResource(debugFile.getBytes(StandardCharsets.UTF_8))));

        mockMvc.perform(get(BASE_URL + "/results/{resultUuid}/download-debug-file", studyUuid, rootNetworkUuid, nodeUuid, resultUuid))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json(debugFile));

        verify(voltageInitService).downloadDebugFile(resultUuid);
    }
}
