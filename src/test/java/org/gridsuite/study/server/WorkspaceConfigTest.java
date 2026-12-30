/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.SingleLineDiagramService;
import org.gridsuite.study.server.service.StudyConfigService;
import org.gridsuite.study.server.utils.TestUtils;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.gridsuite.study.server.utils.wiremock.WireMockUtilsCriteria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.Message;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Ayoub LABIDI <ayoub.labidi at rte-france.com>
 */
@AutoConfigureMockMvc
@SpringBootTest
@DisableElasticsearch
@ContextConfigurationWithTestChannel
@Import(AllowAllAuthTestConfiguration.class)
class WorkspaceConfigTest {
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private OutputDestination output;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private StudyRepository studyRepository;
    @Autowired
    private StudyConfigService studyConfigService;
    @Autowired
    private SingleLineDiagramService singleLineDiagramService;
    @Autowired
    private NetworkModificationTreeService networkModificationTreeService;

    private WireMockServer wireMockServer;

    private static final String STUDY_UPDATE_DESTINATION = "study.update";
    private static final UUID NETWORK_UUID = UUID.fromString("052f64fd-775f-4eb8-89ae-de76b713e349");
    private static final UUID CASE_UUID = UUID.fromString("619c0d0b-acdb-4578-a612-1bc17cc62411");
    private static final UUID WORKSPACES_CONFIG_UUID = UUID.fromString("bd239d4c-b9dc-4d25-9093-4f1362e4b731");
    private static final UUID WORKSPACE_ID = UUID.fromString("3d75aab3-158d-4f94-922e-d96facd9871b");
    private static final UUID NAD_CONFIG_UUID = UUID.fromString("f8b6c4d2-9a1e-4c5d-8f3b-2a7e1d9c5b4a");
    private static final String CLIENT_ID = "aClient";

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
        String baseUrlWireMock = wireMockServer.baseUrl();
        studyConfigService.setStudyConfigServerBaseUri(baseUrlWireMock);
        singleLineDiagramService.setSingleLineDiagramServerBaseUri(baseUrlWireMock);
    }

    @Test
    void testGetWorkspaces() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces";

        String responseBody = "response";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.ok(responseBody)));

        mockMvc.perform(get("/v1/studies/{studyUuid}/workspaces", studyEntity.getId())
                        .header("content-type", "application/json"))
                .andExpect(status().isOk())
                .andReturn();

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, configServerUrl, Map.of());
    }

    @Test
    void testGetWorkspace() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID;

        String responseBody = "response";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.ok(responseBody)));

        mockMvc.perform(get("/v1/studies/{studyUuid}/workspaces/{workspaceId}", studyEntity.getId(), WORKSPACE_ID)
                        .header("content-type", "application/json"))
                .andExpect(status().isOk())
                .andReturn();

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, configServerUrl, Map.of());
    }

    @Test
    void testRenameWorkspace() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID + "/name";

        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.noContent()));

        String body = objectMapper.writeValueAsString("new name");
        mockMvc.perform(put("/v1/studies/{studyUuid}/workspaces/{workspaceId}/name", studyEntity.getId(), WORKSPACE_ID)
                        .header("content-type", "application/json")
                        .content(body))
                .andExpect(status().isNoContent())
                .andReturn();

        checkWorkspaceUpdateMessageReceived(studyEntity.getId());
        WireMockUtilsCriteria.verifyPutRequest(wireMockServer, configServerUrl, false, Map.of(), body);
    }

    @Test
    void testReplaceWorkspace() throws Exception {
        StudyEntity studyEntity = insertStudy();
        UUID sourceWorkspaceId = UUID.randomUUID();
        String workspaceLookupUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID;
        String configServerUrl = "/v1/workspaces/" + WORKSPACE_ID + "/replace";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(workspaceLookupUrl))
                .willReturn(WireMock.ok("{}")));
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.noContent()));

        mockMvc.perform(put("/v1/studies/{studyUuid}/workspaces/{workspaceId}/replace", studyEntity.getId(), WORKSPACE_ID)
                        .param("duplicateFrom", sourceWorkspaceId.toString())
                        .header("clientId", "client-1"))
                .andExpect(status().isNoContent())
                .andReturn();

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, workspaceLookupUrl, Map.of());

        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, STUDY_UPDATE_DESTINATION, 1000);
        assertEquals(studyEntity.getId(), message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.UPDATE_WORKSPACE_RENAMED, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals("client-1", message.getHeaders().get(NotificationService.HEADER_CLIENT_ID));
        assertEquals(WORKSPACE_ID.toString(), new String(message.getPayload()));
        wireMockServer.verify(1, WireMock.putRequestedFor(WireMock.urlPathEqualTo(configServerUrl))
                .withQueryParam("duplicateFrom", WireMock.equalTo(sourceWorkspaceId.toString())));
    }

    @Test
    void testReplaceWorkspaceNotInStudy() throws Exception {
        StudyEntity studyEntity = insertStudy();
        UUID otherStudyWorkspaceId = UUID.randomUUID();
        UUID sourceWorkspaceId = UUID.randomUUID();
        String workspaceLookupUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + otherStudyWorkspaceId;
        String configServerUrl = "/v1/workspaces/" + otherStudyWorkspaceId + "/replace";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(workspaceLookupUrl))
                .willReturn(WireMock.notFound()));

        mockMvc.perform(put("/v1/studies/{studyUuid}/workspaces/{workspaceId}/replace", studyEntity.getId(), otherStudyWorkspaceId)
                        .param("duplicateFrom", sourceWorkspaceId.toString())
                        .header("clientId", "client-1"))
                .andExpect(status().isNotFound());

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, workspaceLookupUrl, Map.of());
        wireMockServer.verify(0, WireMock.putRequestedFor(WireMock.urlPathEqualTo(configServerUrl)));
        assertNull(output.receive(1000, STUDY_UPDATE_DESTINATION));
    }

    @Test
    void testGetPanels() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID + "/panels";

        String responseBody = "response";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.ok(responseBody)));

        mockMvc.perform(get("/v1/studies/{studyUuid}/workspaces/{workspaceId}/panels", studyEntity.getId(), WORKSPACE_ID)
                        .header("content-type", "application/json"))
                .andExpect(status().isOk())
                .andReturn();

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, configServerUrl, Map.of());
    }

    @Test
    void testGetPanelsWithIds() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String panelId1 = UUID.randomUUID().toString();
        String panelId2 = UUID.randomUUID().toString();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID + "/panels";

        String responseBody = "response";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathMatching(configServerUrl + ".*"))
                .willReturn(WireMock.ok(responseBody)));

        mockMvc.perform(get("/v1/studies/{studyUuid}/workspaces/{workspaceId}/panels", studyEntity.getId(), WORKSPACE_ID)
                        .param("panelIds", panelId1, panelId2)
                        .header("content-type", "application/json"))
                .andExpect(status().isOk())
                .andReturn();

        wireMockServer.verify(WireMock.getRequestedFor(WireMock.urlPathEqualTo(configServerUrl))
                .withQueryParam("panelIds", WireMock.equalTo(panelId1))
                .withQueryParam("panelIds", WireMock.equalTo(panelId2)));
    }

    @Test
    void testCreateOrUpdatePanels() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID + "/panels";

        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.ok()
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        String body = "body";

        mockMvc.perform(post("/v1/studies/{studyUuid}/workspaces/{workspaceId}/panels", studyEntity.getId(), WORKSPACE_ID)
                        .header("content-type", "application/json")
                        .content(body))
                .andExpect(status().isNoContent())
                .andReturn();

        checkWorkspacePanelsUpdateMessageReceived(studyEntity.getId());
        WireMockUtilsCriteria.verifyPostRequest(wireMockServer, configServerUrl, Map.of(), 1);
    }

    @Test
    void testDeletePanels() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String configServerUrl = "/v1/workspaces-configs/" + WORKSPACES_CONFIG_UUID + "/workspaces/" + WORKSPACE_ID + "/panels";

        wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo(configServerUrl))
                .willReturn(WireMock.noContent()));

        String body = "body";

        mockMvc.perform(delete("/v1/studies/{studyUuid}/workspaces/{workspaceId}/panels", studyEntity.getId(), WORKSPACE_ID)
                        .header("content-type", "application/json")
                        .content(body))
                .andExpect(status().isNoContent())
                .andReturn();

        checkWorkspacePanelsDeletedMessageReceived(studyEntity.getId());
        WireMockUtilsCriteria.verifyDeleteRequest(wireMockServer, configServerUrl, false, Map.of());
    }

    @Test
    void testSaveNadConfig() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String diagramServerUrl = "/v1/network-area-diagram/config/" + NAD_CONFIG_UUID;
        wireMockServer.stubFor(WireMock.put(WireMock.urlPathEqualTo(diagramServerUrl))
                .willReturn(WireMock.ok()));

        String nadConfig = "{\"voltageLevelIds\":[\"vl1\"],\"positions\":[]}";
        mockMvc.perform(put("/v1/studies/{studyUuid}/workspaces/nad-configs/{nadConfigUuid}", studyEntity.getId(), NAD_CONFIG_UUID)
                        .header("content-type", "application/json")
                        .header(NotificationService.HEADER_CLIENT_ID, CLIENT_ID)
                        .content(nadConfig))
                .andExpect(status().isNoContent());

        WireMockUtilsCriteria.verifyPutRequest(wireMockServer, diagramServerUrl, Map.of(), nadConfig);
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, STUDY_UPDATE_DESTINATION, 1000);
        assertEquals(studyEntity.getId(), message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.UPDATE_WORKSPACE_NAD_CONFIG, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(CLIENT_ID, message.getHeaders().get(NotificationService.HEADER_CLIENT_ID));
        assertEquals(NAD_CONFIG_UUID.toString(), new String(message.getPayload()));
    }

    @Test
    void testGetNadConfig() throws Exception {
        StudyEntity studyEntity = insertStudy();
        String diagramServerUrl = "/v1/network-area-diagram/config/" + NAD_CONFIG_UUID;

        String nadConfig = "{\"voltageLevelIds\":[\"vl1\"]}";
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(diagramServerUrl))
                .willReturn(WireMock.okJson(nadConfig)));

        MvcResult result = mockMvc.perform(get("/v1/studies/{studyUuid}/workspaces/nad-configs/{nadConfigUuid}", studyEntity.getId(), NAD_CONFIG_UUID))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(nadConfig, result.getResponse().getContentAsString());
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, diagramServerUrl, Map.of());
    }

    private StudyEntity insertStudy() {
        StudyEntity studyEntity = TestUtils.createDummyStudy(NETWORK_UUID, CASE_UUID, "", "", UUID.randomUUID());
        studyEntity.setWorkspacesConfigUuid(WORKSPACES_CONFIG_UUID);
        return studyRepository.save(studyEntity);
    }

    private void checkWorkspaceUpdateMessageReceived(UUID studyUuid) {
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, STUDY_UPDATE_DESTINATION, 1000);
        assertEquals(studyUuid, message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.UPDATE_WORKSPACE_RENAMED, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
    }

    private void checkWorkspacePanelsUpdateMessageReceived(UUID studyUuid) {
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, STUDY_UPDATE_DESTINATION, 1000);
        assertEquals(studyUuid, message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.UPDATE_WORKSPACE_PANELS, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
    }

    private void checkWorkspacePanelsDeletedMessageReceived(UUID studyUuid) {
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, STUDY_UPDATE_DESTINATION, 1000);
        assertEquals(studyUuid, message.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.DELETE_WORKSPACE_PANELS, message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
    }

    @AfterEach
    void tearDown() {
        wireMockServer.stop();
        studyRepository.findAll().forEach(s -> networkModificationTreeService.doDeleteTree(s.getId()));
        studyRepository.deleteAll();
    }
}
