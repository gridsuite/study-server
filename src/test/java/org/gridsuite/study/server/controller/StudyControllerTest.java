/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.gridsuite.study.server.dto.InvalidateNodeTreeParameters;
import org.gridsuite.study.server.dto.modification.ModificationApplicationContext;
import org.gridsuite.study.server.dto.modification.NetworkModificationResult;
import org.gridsuite.study.server.dto.modification.NetworkModificationsResult;
import org.gridsuite.study.server.nodeactivity.NetworkModificationActivityRunnerService;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.service.DirectoryService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.util.Pair;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.gridsuite.study.server.StudyConstants.HEADER_USER_ID;
import static org.gridsuite.study.server.utils.JsonUtils.getModificationContextJsonString;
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
    private static final String URI_NETWORK_MODIFICATIONS_MULTIPLE = "/v1/network-modifications/multiple";

    @Mock
    private StudyService studyService;

    @Mock
    private NetworkModificationTreeService networkModificationTreeService;

    @Mock
    private NetworkModificationActivityRunnerService networkModificationActivityRunnerService;

    @Mock
    private RootNetworkService rootNetworkService;

    @Mock
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private DirectoryService directoryService;

    @Mock
    private NodeActivityRunnerService nodeActivityRunnerService;

    @Autowired
    private NetworkModificationRestService networkModificationRestService;

    @Autowired
    private ObjectMapper mapper;

    private WireMockServer wireMockServer;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        networkModificationRestService.setNetworkModificationServerBaseUri(wireMockServer.baseUrl());

        NetworkModificationService networkModificationService = new NetworkModificationService(networkModificationTreeService, rootNetworkService,
            rootNetworkNodeInfoService, networkModificationRestService, notificationService, directoryService, nodeActivityRunnerService);
        StudyController controller = new StudyController(studyService, null, networkModificationTreeService, null, null, null, null, null,
            null, networkModificationActivityRunnerService, null, null, null, networkModificationService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
    }

    @Test
    void testCreateNetworkModifications() throws Exception {
        UUID studyUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        UUID groupUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        UUID networkUuid = UUID.randomUUID();
        RootNetworkEntity rootNetworkEntity = RootNetworkEntity.builder().id(rootNetworkUuid).networkUuid(networkUuid).build();
        ModificationApplicationContext applicationContext = new ModificationApplicationContext(networkUuid, "variant_1", UUID.randomUUID(), nodeUuid, "tag");

        doAnswer(invocation -> {
            invocation.getArgument(3, Runnable.class).run();
            return null;
        }).when(networkModificationActivityRunnerService).runWith(any(UUID.class), any(UUID.class), anyString(), any(Runnable.class));
        when(networkModificationTreeService.getModificationGroupUuid(nodeUuid)).thenReturn(groupUuid);
        when(rootNetworkService.getStudyRootNetworks(studyUuid)).thenReturn(List.of(rootNetworkEntity));
        when(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkUuid, nodeUuid, networkUuid)).thenReturn(applicationContext);

        NetworkModificationsResult networkModificationsResult = new NetworkModificationsResult(
            List.of(UUID.randomUUID(), UUID.randomUUID()),
            List.of(Optional.of(NetworkModificationResult.builder().build())));
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(URI_NETWORK_MODIFICATIONS_MULTIPLE))
            .willReturn(WireMock.ok()
                .withBody(mapper.writeValueAsString(networkModificationsResult))
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)));

        mockMvc.perform(post(BASE_URL + "/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/multiple", studyUuid, nodeUuid)
                .content(MODIFICATIONS)
                .contentType(MediaType.APPLICATION_JSON)
                .param("composite", "true"))
            .andExpect(status().isOk())
            .andExpect(content().string(""));

        // tests controller
        verify(studyService).assertIsNodeNotReadOnly(nodeUuid);
        verify(networkModificationTreeService).invalidateNodeTreeWithLF(studyUuid, nodeUuid, InvalidateNodeTreeParameters.ComputationsInvalidationMode.ALL);

        // tests call to network-modification-server done by NetworkModificationRestService.createModifications
        String expectedBody = getModificationContextJsonString(mapper, Pair.of(MODIFICATIONS, List.of(applicationContext)));
        wireMockServer.verify(1, WireMock.postRequestedFor(WireMock.urlPathEqualTo(URI_NETWORK_MODIFICATIONS_MULTIPLE))
            .withQueryParam("groupUuid", WireMock.equalTo(groupUuid.toString()))
            .withQueryParam("composite", WireMock.equalTo("true"))
            .withHeader(HEADER_USER_ID, WireMock.equalTo(USER_ID))
            .withRequestBody(WireMock.equalToJson(expectedBody)));

        // tests result handling in NetworkModificationService
        verify(networkModificationTreeService).handleNetworkModificationApplyResult(eq(studyUuid), eq(nodeUuid), eq(rootNetworkUuid), any(NetworkModificationResult.class));
        verify(notificationService).emitModificationsUpdated(eq(studyUuid), eq(nodeUuid), anyList());
        verify(notificationService).emitElementUpdated(studyUuid, USER_ID);
    }
}
