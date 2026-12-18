/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.studycontroller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.powsybl.network.store.client.PreloadingStrategy;
import com.powsybl.network.store.model.VariantInfos;
import com.powsybl.ws.commons.error.PowsyblWsProblemDetail;
import org.gridsuite.study.server.StudyConstants;
import org.gridsuite.study.server.dto.*;
import org.gridsuite.study.server.dto.modification.ModificationApplicationContext;
import org.gridsuite.study.server.dto.modification.ModificationType;
import org.gridsuite.study.server.dto.modification.NetworkModificationsResult;
import org.gridsuite.study.server.dto.networkexport.ExportNetworkStatus;
import org.gridsuite.study.server.dto.networkexport.NetworkExportReceiver;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.gridsuite.study.server.dto.networkexport.PermissionType;
import org.gridsuite.study.server.networkmodificationtree.dto.*;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.notification.dto.AlertLevel;
import org.gridsuite.study.server.notification.dto.StudyAlert;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.service.*;
import org.gridsuite.study.server.utils.MatcherReport;
import org.gridsuite.study.server.utils.TestUtils;
import org.gridsuite.study.server.utils.wiremock.ReportLogSearchWireMockVerifier;
import org.gridsuite.study.server.utils.wiremock.WireMockUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.util.Pair;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.GenericMessage;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.gridsuite.study.server.StudyConstants.*;
import static org.gridsuite.study.server.notification.NotificationService.DEFAULT_ERROR_MESSAGE;
import static org.gridsuite.study.server.notification.NotificationService.HEADER_EXPORT_UUID;
import static org.gridsuite.study.server.utils.JsonUtils.getModificationContextJsonString;
import static org.gridsuite.study.server.utils.MatcherBasicStudyInfos.createMatcherStudyBasicInfos;
import static org.gridsuite.study.server.utils.MatcherCreatedStudyBasicInfos.createMatcherCreatedStudyBasicInfos;
import static org.gridsuite.study.server.utils.MatcherStudyInfos.createMatcherStudyInfos;
import static org.gridsuite.study.server.utils.TestUtils.USER_DEFAULT_PROFILE_JSON;
import static org.gridsuite.study.server.utils.TestUtils.checkUpdateStatusMessagesReceived;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StudyTest extends StudyTestBase {

    @Autowired
    StudyService studyService;

    @Autowired
    StudyRootNetworkService studyRootNetworkService;

    @MockitoSpyBean
    RootNetworkService rootNetworkService;

    @Test
    void test() throws Exception {
        MvcResult result;
        String resultAsString;
        String userId = "userId";

        //empty list
        List<CreatedStudyBasicInfos> createdStudyBasicInfosList = studyService.getStudies();

        assertTrue(createdStudyBasicInfosList.isEmpty());

        //empty list
        mockMvc.perform(get("/v1/study_creation_requests")).andExpectAll(status().isOk(),
            content().contentType(MediaType.APPLICATION_JSON), content().string("[]"));

        //insert a study
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);

        // check the study
        result = mockMvc.perform(get("/v1/studies/{studyUuid}", studyUuid))
            .andExpectAll(status().isOk(), content().contentType(MediaType.APPLICATION_JSON)).andReturn();

        resultAsString = result.getResponse().getContentAsString();
        StudyInfos infos = mapper.readValue(resultAsString, StudyInfos.class);

        assertThat(infos, createMatcherStudyInfos(studyUuid));

        //insert a study with a non-existing case and except exception
        UUID stubCaseNotExistsId = wireMockStubs.caseServer.stubCaseExists(NOT_EXISTING_CASE_UUID, false);
        result = mockMvc.perform(post("/v1/studies/cases/{caseUuid}",
                NOT_EXISTING_CASE_UUID, "false").param(CASE_FORMAT, "XIIDM"))
            .andExpectAll(status().isNotFound(), content().contentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE)).andReturn();
        var problemDetail = mapper.readValue(result.getResponse().getContentAsString(), PowsyblWsProblemDetail.class);
        assertEquals("The case '" + NOT_EXISTING_CASE_UUID + "' does not exist", problemDetail.getDetail());

        wireMockStubs.caseServer.verifyCaseExists(stubCaseNotExistsId, NOT_EXISTING_CASE_UUID);

        createdStudyBasicInfosList = studyService.getStudies();

        assertThat(createdStudyBasicInfosList.get(0), createMatcherCreatedStudyBasicInfos(studyUuid));

        //insert the same study but with another user (should work)
        //even with the same name should work
        studyUuid = createStudyWithStubs("userId2", CASE_UUID);

        createdStudyBasicInfosList = studyService.getStudies();

        assertThat(createdStudyBasicInfosList.get(1),
            createMatcherCreatedStudyBasicInfos(studyUuid));

        UUID randomUuid = UUID.randomUUID();
        //get a non-existing study -> 404 not found
        result = mockMvc.perform(get("/v1/studies/{studyUuid}", randomUuid))
            .andExpectAll(status().isNotFound(),
                content().contentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE))
            .andReturn();
        problemDetail = mapper.readValue(result.getResponse().getContentAsString(), PowsyblWsProblemDetail.class);
        assertEquals("Study not found", problemDetail.getDetail());

        UUID studyNameUserIdUuid = studyRepository.findAll().get(0).getId();

        // expect only 1 study (public one) since the other is private and we use
        // another userId
        createdStudyBasicInfosList = studyService.getStudies();
        assertEquals(2, createdStudyBasicInfosList.size());

        //get available export format
        UUID stubExportFormatsId = wireMockStubs.networkConversionServer.stubExportFormats("[\"CGMES\",\"UCTE\",\"XIIDM\"]");
        mockMvc.perform(get("/v1/export-network-formats")).andExpectAll(status().isOk(),
            content().string("[\"CGMES\",\"UCTE\",\"XIIDM\"]"));

        wireMockStubs.networkConversionServer.verifyExportFormats(stubExportFormatsId);

        //export a network
        UUID stubNetworkExportId = wireMockStubs.networkConversionServer.stubNetworkExport(NETWORK_UUID_STRING, "XIIDM", UUID.randomUUID().toString());
        UUID rootNodeUuid = getRootNodeUuid(studyNameUserIdUuid);
        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}?fileName=myFileName",
            studyNameUserIdUuid, firstRootNetworkUuid, rootNodeUuid, "XIIDM")).andExpect(status().isOk());
        wireMockStubs.networkConversionServer.verifyNetworkExport(stubNetworkExportId, NETWORK_UUID_STRING, "XIIDM",
            Map.of("fileName", WireMock.equalTo("myFileName")));

        stubNetworkExportId = wireMockStubs.networkConversionServer.stubNetworkExport(NETWORK_UUID_STRING, "XIIDM", UUID.randomUUID().toString());
        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}?compression=GZIP&fileName=myFileName",
            studyNameUserIdUuid, firstRootNetworkUuid, rootNodeUuid, "XIIDM")).andExpect(status().isOk());
        wireMockStubs.networkConversionServer.verifyNetworkExport(stubNetworkExportId, NETWORK_UUID_STRING, "XIIDM",
            Map.of("compression", WireMock.equalTo(CompressionType.GZIP.name()), "fileName", WireMock.equalTo("myFileName")));

        stubNetworkExportId = wireMockStubs.networkConversionServer.stubNetworkExport(NETWORK_UUID_STRING, "XIIDM", UUID.randomUUID().toString());
        mockMvc.perform(
                post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}?fileName=myFileName&formatParameters=%7B%22iidm.export.xml.indent%22%3Afalse%7D",
                        studyNameUserIdUuid, firstRootNetworkUuid, rootNodeUuid, "XIIDM")
            ).andExpect(status().isOk());
        wireMockStubs.networkConversionServer.verifyNetworkExport(stubNetworkExportId, NETWORK_UUID_STRING, "XIIDM",
            Map.of("fileName", WireMock.equalTo("myFileName")));

        NetworkModificationNode modificationNode1 = createNetworkModificationNode(studyNameUserIdUuid, rootNodeUuid, UUID.randomUUID(), VARIANT_ID, "node 3", userId);
        UUID modificationNode1Uuid = modificationNode1.getId();

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}?fileName=myFileName", studyNameUserIdUuid, firstRootNetworkUuid,
                modificationNode1Uuid, "XIIDM")
            ).andExpect(status().isInternalServerError());

        rootNetworkNodeInfoService.updateRootNetworkNode(modificationNode1.getId(), studyTestUtils.getOneRootNetworkUuid(studyNameUserIdUuid),
            RootNetworkNodeInfo.builder().nodeBuildStatus(NodeBuildStatus.from(BuildStatus.BUILT)).build());

        stubNetworkExportId = wireMockStubs.networkConversionServer.stubNetworkExport(NETWORK_UUID_STRING, "XIIDM", UUID.randomUUID().toString());

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}?fileName=myFileName",
                studyNameUserIdUuid,
                firstRootNetworkUuid,
                modificationNode1Uuid,
                "XIIDM"))
            .andExpect(status().isOk());

        wireMockStubs.networkConversionServer.verifyNetworkExport(stubNetworkExportId, NETWORK_UUID_STRING, "XIIDM",
            Map.of("variantId", WireMock.equalTo(VARIANT_ID), "fileName", WireMock.equalTo("myFileName")));
    }

    @Test
    void testExportNetworkErrors() throws Exception {
        //insert a study
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);

        UUID stubNetworkExportErrorId = wireMockStubs.networkConversionServer.stubNetworkExportError(NETWORK_UUID_STRING, "ERROR");

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
                studyUuid, firstRootNetworkUuid, rootNodeUuid, "ERROR")
                .param("fileName", "myFileName")
                )
            .andExpect(status().is5xxServerError());

        wireMockStubs.networkConversionServer.verifyNetworkExport(stubNetworkExportErrorId, NETWORK_UUID_STRING, "ERROR",
            Map.of("fileName", WireMock.equalTo("myFileName")));
    }

    @Test
    void testConsumeNetworkExportFinishedSuccess() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        NetworkExportReceiver receiver = new NetworkExportReceiver(studyUuid, userId);
        String receiverJson = mapper.writeValueAsString(receiver);
        String encodedReceiver = URLEncoder.encode(receiverJson, StandardCharsets.UTF_8);
        Map<String, Object> headers = new HashMap<>();
        headers.put(HEADER_RECEIVER, encodedReceiver);
        headers.put(HEADER_EXPORT_UUID, EXPORT_UUID.toString());
        Message<String> message = new GenericMessage<>("", headers);
        consumeService.consumeNetworkExportFinished(message);
        var mess = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertNotNull(mess);
        assertEquals(EXPORT_UUID, mess.getHeaders().get(HEADER_EXPORT_UUID));
        assertNull(mess.getHeaders().get(NotificationService.HEADER_ERROR));
    }

    @Test
    void testConsumeNetworkExportFailed() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID exportUuid = UUID.randomUUID();
        networkModificationTreeService.updateExportNetworkStatus(getRootNodeUuid(studyUuid), exportUuid, ExportNetworkStatus.RUNNING);

        NetworkExportReceiver receiver = new NetworkExportReceiver(studyUuid, userId);
        NodeExportInfos exportInfos = new NodeExportInfos(true, UUID.randomUUID(), "myFileName", "description");
        String errorMessage = "Network export failed";
        Map<String, Object> headers = new HashMap<>();
        headers.put(HEADER_RECEIVER, URLEncoder.encode(mapper.writeValueAsString(receiver), StandardCharsets.UTF_8));
        headers.put(HEADER_EXPORT_UUID, exportUuid.toString());
        headers.put(HEADER_EXPORT_INFOS, URLEncoder.encode(mapper.writeValueAsString(exportInfos), StandardCharsets.UTF_8));
        headers.put(StudyConstants.HEADER_ERROR_MESSAGE, errorMessage);

        consumeService.consumeNetworkExportFailed().accept(new GenericMessage<>("", headers));

        verify(caseService, never()).createCase(any(), any());
        assertEquals(ExportNetworkStatus.FAILED, networkModificationTreeService.getExportNetworkStatus(exportUuid));

        var mess = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertNotNull(mess);
        assertEquals(NotificationService.NETWORK_EXPORT_FINISHED, mess.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(exportUuid, mess.getHeaders().get(HEADER_EXPORT_UUID));
        assertEquals(true, mess.getHeaders().get(NotificationService.HEADER_EXPORT_TO_GRID_EXPLORE));
        assertEquals("myFileName", mess.getHeaders().get(NotificationService.HEADER_FILE_NAME));
        assertEquals(errorMessage, mess.getHeaders().get(NotificationService.HEADER_ERROR));
    }

    @Test
    void testConsumeNetworkExportFinishedWithoutReceiver() {
        consumeService.consumeNetworkExportFinished(new GenericMessage<>("", Map.of(HEADER_EXPORT_UUID, EXPORT_UUID.toString())));

        verify(consumeService, never()).createCase(any(), any(), any(), any());
        assertNull(output.receive(TIMEOUT, studyUpdateDestination));
    }

    @Test
    void testConsumeNetworkExportFinishedToGridExplore() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID exportUuid = UUID.randomUUID();
        networkModificationTreeService.updateExportNetworkStatus(getRootNodeUuid(studyUuid), exportUuid, ExportNetworkStatus.RUNNING);
        NodeExportInfos exportInfos = new NodeExportInfos(true, UUID.randomUUID(), "myFileName", "description");
        Map<String, Object> headers = buildNetworkExportHeaders(studyUuid, userId, exportUuid, exportInfos);
        headers.put(HEADER_S3_KEY, "s3Key");
        headers.put(HEADER_EXPORT_CONTENT_TYPE, "application/zip");
        doNothing().when(consumeService).createCase(any(), any(), any(), any());

        consumeService.consumeNetworkExportFinished().accept(new GenericMessage<>("", headers));

        verify(consumeService).createCase("s3Key", exportInfos, userId, "application/zip");
        assertEquals(ExportNetworkStatus.SUCCESS, networkModificationTreeService.getExportNetworkStatus(exportUuid));
        assertNetworkExportFinishedMessage(exportUuid, true, "myFileName", null);
    }

    @Test
    void testConsumeNetworkExportFinishedWithCaseCreationError() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID exportUuid = UUID.randomUUID();
        networkModificationTreeService.updateExportNetworkStatus(getRootNodeUuid(studyUuid), exportUuid, ExportNetworkStatus.RUNNING);
        NodeExportInfos exportInfos = new NodeExportInfos(true, UUID.randomUUID(), "myFileName", "description");
        doThrow(new RuntimeException("Case creation error")).when(consumeService).createCase(any(), any(), any(), any());

        consumeService.consumeNetworkExportFinished().accept(new GenericMessage<>("", buildNetworkExportHeaders(studyUuid, userId, exportUuid, exportInfos)));

        assertEquals(ExportNetworkStatus.FAILED, networkModificationTreeService.getExportNetworkStatus(exportUuid));
        assertNetworkExportFinishedMessage(exportUuid, true, "myFileName", "Case creation error");
    }

    @Test
    void testConsumeNetworkExportFinishedWithExceptionWithoutMessage() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID exportUuid = UUID.randomUUID();
        networkModificationTreeService.updateExportNetworkStatus(getRootNodeUuid(studyUuid), exportUuid, ExportNetworkStatus.RUNNING);
        NodeExportInfos exportInfos = new NodeExportInfos(true, UUID.randomUUID(), "myFileName", "description");
        doThrow(new RuntimeException()).when(consumeService).createCase(any(), any(), any(), any());

        consumeService.consumeNetworkExportFinished().accept(new GenericMessage<>("", buildNetworkExportHeaders(studyUuid, userId, exportUuid, exportInfos)));

        assertEquals(ExportNetworkStatus.FAILED, networkModificationTreeService.getExportNetworkStatus(exportUuid));
        assertNetworkExportFinishedMessage(exportUuid, true, "myFileName", "Network export failed");
    }

    @Test
    void testConsumeNetworkExportFailedWithoutErrorMessage() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID exportUuid = UUID.randomUUID();
        networkModificationTreeService.updateExportNetworkStatus(getRootNodeUuid(studyUuid), exportUuid, ExportNetworkStatus.RUNNING);
        NodeExportInfos exportInfos = new NodeExportInfos(false, null, "myFileName", null);

        consumeService.consumeNetworkExportFailed().accept(new GenericMessage<>("", buildNetworkExportHeaders(studyUuid, userId, exportUuid, exportInfos)));

        verify(consumeService, never()).createCase(any(), any(), any(), any());
        assertEquals(ExportNetworkStatus.FAILED, networkModificationTreeService.getExportNetworkStatus(exportUuid));
        assertNetworkExportFinishedMessage(exportUuid, false, "myFileName", "Network export failed");
    }

    @Test
    void testConsumeNetworkExportFailedWithInvalidExportInfos() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(userId, CASE_UUID);
        UUID exportUuid = UUID.randomUUID();
        networkModificationTreeService.updateExportNetworkStatus(getRootNodeUuid(studyUuid), exportUuid, ExportNetworkStatus.RUNNING);
        Map<String, Object> headers = buildNetworkExportHeaders(studyUuid, userId, exportUuid, null);
        headers.put(HEADER_EXPORT_INFOS, "not a json");
        headers.put(StudyConstants.HEADER_ERROR_MESSAGE, "Export error");

        consumeService.consumeNetworkExportFailed().accept(new GenericMessage<>("", headers));

        // the original export error is kept, not the parsing one
        assertEquals(ExportNetworkStatus.FAILED, networkModificationTreeService.getExportNetworkStatus(exportUuid));
        assertNetworkExportFinishedMessage(exportUuid, false, "", "Export error");
    }

    private Map<String, Object> buildNetworkExportHeaders(UUID studyUuid, String userId, UUID exportUuid, NodeExportInfos exportInfos) throws Exception {
        Map<String, Object> headers = new HashMap<>();
        headers.put(HEADER_RECEIVER, URLEncoder.encode(mapper.writeValueAsString(new NetworkExportReceiver(studyUuid, userId)), StandardCharsets.UTF_8));
        headers.put(HEADER_EXPORT_UUID, exportUuid.toString());
        if (exportInfos != null) {
            headers.put(HEADER_EXPORT_INFOS, URLEncoder.encode(mapper.writeValueAsString(exportInfos), StandardCharsets.UTF_8));
        }
        return headers;
    }

    private void assertNetworkExportFinishedMessage(UUID exportUuid, boolean exportToGridExplore, String fileName, String errorMessage) {
        var mess = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertNotNull(mess);
        assertEquals(NotificationService.NETWORK_EXPORT_FINISHED, mess.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(exportUuid, mess.getHeaders().get(HEADER_EXPORT_UUID));
        assertEquals(exportToGridExplore, mess.getHeaders().get(NotificationService.HEADER_EXPORT_TO_GRID_EXPLORE));
        assertEquals(fileName, mess.getHeaders().get(NotificationService.HEADER_FILE_NAME));
        assertEquals(errorMessage, mess.getHeaders().get(NotificationService.HEADER_ERROR));
    }

    @Test
    void testCreateStudyWithDuplicateCase() throws Exception {
        createStudyWithDuplicateCase("userId", CASE_UUID);
    }

    @Test
    void testDeleteStudy() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        StudyEntity studyEntity = studyRepository.findById(studyUuid).orElseThrow();
        studyEntity.setVoltageInitParametersUuid(UUID.randomUUID()); // does not have default params
        studyEntity.setNetworkVisualizationParametersUuid(UUID.randomUUID());
        studyEntity.setSpreadsheetConfigCollectionUuid(UUID.randomUUID());
        studyEntity.setWorkspacesConfigUuid(UUID.randomUUID());
        studyRepository.save(studyEntity);

        UUID stubUuid = wireMockStubs.stubNetworkModificationDeleteGroup();
        UUID stubDeleteCaseId = wireMockStubs.caseServer.stubDeleteCase(CASE_UUID_STRING);
        DeleteStudyStubs deleteStudyStubs = setupDeleteStudyStubs();

        mockMvc.perform(delete("/v1/studies/{studyUuid}", studyUuid))
            .andExpect(status().isOk());

        assertTrue(studyRepository.findById(studyUuid).isEmpty());

        wireMockStubs.verifyNetworkModificationDeleteGroup(stubUuid);
        wireMockStubs.caseServer.verifyDeleteCase(stubDeleteCaseId, CASE_UUID_STRING);
        deleteStudyStubs.verify(wireMockStubs, computationServerStubs, 10); // voltageInit, loadFlow, securityAnalysis, sensitivityAnalysis, stateEstimation, pccMin, dynamic, shortCircuit
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void testDeleteStudyWithError(final CapturedOutput capturedOutput) throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        StudyEntity studyEntity = studyRepository.findById(studyUuid).orElseThrow();
        studyEntity.setLoadFlowParametersUuid(null);
        studyEntity.setShortCircuitParametersUuid(null);
        studyEntity.setSecurityAnalysisParametersUuid(null);
        studyEntity.setVoltageInitParametersUuid(null);
        studyEntity.setSensitivityAnalysisParametersUuid(null);
        studyEntity.setStateEstimationParametersUuid(null);
        studyEntity.setPccMinParametersUuid(null);
        studyEntity.setSpreadsheetConfigCollectionUuid(UUID.randomUUID());
        studyEntity.setWorkspacesConfigUuid(UUID.randomUUID());
        studyRepository.save(studyEntity);

        // We ignore error when remote data async remove
        // Log only
        doAnswer(invocation -> {
            throw new InterruptedException();
        }).when(caseService).deleteCase(any());
        UUID stubUuid = wireMockStubs.stubNetworkModificationDeleteGroup();
        DeleteStudyStubs deleteStudyStubs = setupDeleteStudyStubs();

        mockMvc.perform(delete("/v1/studies/{studyUuid}", studyUuid))
            .andExpectAll(status().isOk());
        assertTrue(capturedOutput.getOut().contains(StudyServerExecutionService.class.getName() + " - " + CompletionException.class.getName() + ": " + InterruptedException.class.getName()));

        wireMockStubs.verifyNetworkModificationDeleteGroup(stubUuid);
        deleteStudyStubs.verify(wireMockStubs, computationServerStubs, 3); // loadflow, security, sensitivity, stateEstimation, shortCircuit, pccMin
    }

    @Test
    void testDeleteStudyWithNonExistingCase() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID nonExistingCaseUuid = UUID.randomUUID();

        UUID stubUuid = wireMockStubs.stubNetworkModificationDeleteGroup();

        // Changing the study case uuid with a non-existing case
        StudyEntity studyEntity = studyRepository.findById(studyUuid).orElse(null);
        assertNotNull(studyEntity);
        RootNetworkEntity rootNetworkEntity = studyTestUtils.getOneRootNetwork(studyUuid);
        rootNetworkEntity.setCaseUuid(nonExistingCaseUuid);
        rootNetworkRepository.save(rootNetworkEntity);

        UUID stubDeleteCaseId = wireMockStubs.caseServer.stubDeleteCase(nonExistingCaseUuid.toString());
        DeleteStudyStubs deleteStudyStubs = setupDeleteStudyStubs();

        mockMvc.perform(delete("/v1/studies/{studyUuid}", studyUuid))
            .andExpect(status().isOk());

        assertTrue(studyRepository.findById(studyUuid).isEmpty());

        wireMockStubs.verifyNetworkModificationDeleteGroup(stubUuid);
        wireMockStubs.caseServer.verifyDeleteCase(stubDeleteCaseId, nonExistingCaseUuid.toString());
        deleteStudyStubs.verify(wireMockStubs, computationServerStubs, 10);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void testInvalidReportIdIsLogged(final CapturedOutput capturedOutput) throws Exception {
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        UUID nodeUuid = UUID.randomUUID();
        String invalidReportId = "not-a-uuid";
        String url = String.format("/v1/studies/%s/root-networks/%s/nodes/%s/report/logs", studyUuid, rootNetworkUuid, nodeUuid);

        mockMvc.perform(get(url).param("reportId", invalidReportId))
            .andExpect(status().isInternalServerError());

        String output = capturedOutput.getOut();
        String expectedFragment = String.format(
            "method=GET uri=%s?reportId=%s paramCausingIssue=reportId valueOfParamCausingIssue=%s",
            url,
            invalidReportId,
            invalidReportId);
        assertTrue(output.contains(expectedFragment), output);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void testInvalidRequestWithoutParamsIsLogged(final CapturedOutput capturedOutput) throws Exception {
        UUID studyUuid = UUID.randomUUID();
        UUID rootNetworkUuid = UUID.randomUUID();
        String nodeUuid = "UUID.randomUUID()";
        String url = String.format("/v1/studies/%s/root-networks/%s/nodes/%s/report/logs", studyUuid, rootNetworkUuid, nodeUuid);

        mockMvc.perform(get(url))
                .andExpect(status().isInternalServerError());

        String output = capturedOutput.getOut();
        String expectedFragment = String.format(
                "method=GET uri=%s paramCausingIssue=nodeUuid valueOfParamCausingIssue=%s",
                url,
                nodeUuid);
        assertTrue(output.contains(expectedFragment), output);
    }

    @Test
    void testMetadata() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID oldStudyUuid = studyUuid;

        studyUuid = createStudyWithStubs("userId2", CASE_UUID);

        MvcResult mvcResult = mockMvc
                .perform(get("/v1/studies/metadata?ids="
                        + Stream.of(oldStudyUuid, studyUuid).map(Object::toString).collect(Collectors.joining(",")))
                        )
                .andExpectAll(status().isOk(), content().contentType(MediaType.APPLICATION_JSON)).andReturn();
        String resultAsString = mvcResult.getResponse().getContentAsString();
        List<CreatedStudyBasicInfos> createdStudyBasicInfosList = mapper.readValue(resultAsString, new TypeReference<>() { });

        assertNotNull(createdStudyBasicInfosList);
        assertEquals(2, createdStudyBasicInfosList.size());
        if (!createdStudyBasicInfosList.get(0).getId().equals(oldStudyUuid)) {
            Collections.reverse(createdStudyBasicInfosList);
        }
        assertTrue(createMatcherCreatedStudyBasicInfos(oldStudyUuid)
                .matchesSafely(createdStudyBasicInfosList.get(0)));
        assertTrue(createMatcherCreatedStudyBasicInfos(studyUuid)
                .matchesSafely(createdStudyBasicInfosList.get(1)));
    }

    @Test
    void testNotifyStudyMetadataUpdated() throws Exception {
        UUID studyUuid = UUID.randomUUID();
        mockMvc.perform(post("/v1/studies/{studyUuid}/notification", studyUuid)
                )
            .andExpect(status().isOk());
        checkStudyMetadataUpdatedMessagesReceived();
    }

    @Test
    void testUnloadStudy() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID secondRootNetworkUuid = UUID.randomUUID();
        UUID secondNetworkUuid = UUID.randomUUID();
        RootNetworkInfos secondRootNetworkInfos = RootNetworkInfos.builder()
            .id(secondRootNetworkUuid)
            .name("secondRootNetwork")
            .tag("RN_2")
            .networkInfos(new NetworkInfos(secondNetworkUuid, "secondNetwork"))
            .caseInfos(new CaseInfos(UUID.randomUUID(), UUID.randomUUID(), "secondCase", "UCTE"))
            .reportUuid(UUID.randomUUID())
            .build();

        UUID stubDeleteReportsId = wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/reports"))
            .willReturn(WireMock.ok())).getId();
        wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/network-modifications/index"))
            .willReturn(WireMock.ok()));
        UUID stubDeleteStashedId = wireMockServer.stubFor(WireMock.delete(WireMock.urlPathEqualTo("/v1/groups/stashed-modifications"))
            .willReturn(WireMock.ok())).getId();
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo("/v1/network-modifications/root-network-tag"))
            .willReturn(WireMock.ok()));
        rootNetworkService.insertCreationRequest(studyUuid, secondRootNetworkInfos, "userId");
        studyRootNetworkService.createRootNetwork(studyUuid, secondRootNetworkInfos);
        wireMockServer.resetRequests();

        mockMvc.perform(post("/v1/studies/{studyUuid}/unload", studyUuid)
                .header(USER_ID_HEADER, "userId"))
            .andExpect(status().isOk());

        WireMockUtils.verifyDeleteRequest(wireMockServer, stubDeleteReportsId, "/v1/reports", false, Map.of(), 3);
        WireMockUtils.verifyDeleteRequest(wireMockServer, stubDeleteStashedId, "/v1/groups/stashed-modifications", false, Map.of(), 1);

        verify(rootNetworkService, times(2)).invalidateRootNetworkRemoteInfos(any(), eq(true), eq(false));
        verify(networkStoreService, times(1)).deleteNetwork(NETWORK_UUID);
        verify(networkStoreService, times(1)).deleteNetwork(secondNetworkUuid);
        verify(equipmentInfosService, times(1)).deleteEquipmentIndexes(NETWORK_UUID);
        verify(equipmentInfosService, times(1)).deleteEquipmentIndexes(secondNetworkUuid);

        List<UUID> allRootNetworkUuids = rootNetworkService.getStudyRootNetworkIds(studyUuid);
        assertEquals(2, allRootNetworkUuids.size());
        assertEquals(RootNetworkLoadStatus.UNLOADED, rootNetworkRepository.findById(firstRootNetworkUuid).orElseThrow().getLoadStatus());
        assertEquals(RootNetworkLoadStatus.UNLOADED, rootNetworkRepository.findById(secondRootNetworkUuid).orElseThrow().getLoadStatus());
        assertEquals(RootNetworkIndexationStatus.NOT_INDEXED, rootNetworkRepository.findById(firstRootNetworkUuid).orElseThrow().getIndexationStatus());
        assertEquals(RootNetworkIndexationStatus.NOT_INDEXED, rootNetworkRepository.findById(secondRootNetworkUuid).orElseThrow().getIndexationStatus());
        TestUtils.assertQueuesEmptyThenClear(List.of(elementUpdateDestination), output);
    }

    @Test
    void testLogsReport() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathMatching("/v1/reports/[^/]+"))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(REPORT_TEST))));

        MvcResult mvcResult = mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/parent-nodes-report?reportType=NETWORK_MODIFICATION", studyUuid,
                firstRootNetworkUuid, rootNodeUuid))
            .andExpect(status().isOk()).andReturn();
        String resultAsString = mvcResult.getResponse().getContentAsString();
        List<Report> reports = mapper.readValue(resultAsString, new TypeReference<>() { });
        assertEquals(1, reports.size());
        assertThat(reports.get(0), new MatcherReport(REPORT_TEST));
        wireMockStubs.verifyGetReport();
    }

    /** Verifies search-term forwarding independently of the message filter. */
    @ParameterizedTest
    @ValueSource(strings = {
        "French",
        "|x|",
        "2 French branch(es) have r > |x| (may cause numerical issues)",
        "A&B",
        "A+B",
        "100%",
        "%41",
        "#test",
        "a=b",
        "{test}",
        "répartition",
        "A\\B",
        "logs/search",
        ": euro"
    })
    void testGetSearchTermMatchesInFilteredLogs(String searchTerm) throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        String reportPath = "/v1/reports/" + REPORT_ID + "/logs/search";
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(reportPath))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(List.of()))));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search",
                studyUuid, firstRootNetworkUuid, rootNodeUuid)
                .param("reportId", REPORT_ID.toString())
                .param("searchTerm", searchTerm)
                .param("pageSize", "10")
                .param("severityLevels", "WARN", "INFO"))
            .andExpect(status().isOk());

        ReportLogSearchWireMockVerifier.verifyGetRequest(wireMockServer, reportPath, Map.of(
            "searchTerm", List.of(searchTerm),
            "pageSize", List.of("10"),
            "severityLevels", List.of("WARN", "INFO")
        ));
    }

    /** Verifies that the individual-report route preserves the message-filter encoding contract. */
    @Test
    void testGetSearchTermMatchesInFilteredLogsWithMessageFilter() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        String reportPath = "/v1/reports/" + REPORT_ID + "/logs/search";
        String messageFilter = "A&B + %41 {filter} répartition";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(reportPath))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(List.of()))));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search",
                studyUuid, firstRootNetworkUuid, rootNodeUuid)
                .param("reportId", REPORT_ID.toString())
                .param("searchTerm", "French")
                .param("pageSize", "10")
                .param("severityLevels", "WARN", "INFO")
                .param("message", messageFilter))
            .andExpect(status().isOk());

        ReportLogSearchWireMockVerifier.verifyGetRequest(wireMockServer, reportPath, Map.of(
            "searchTerm", List.of("French"),
            "pageSize", List.of("10"),
            "severityLevels", List.of("WARN", "INFO"),
            "message", List.of(URLEncoder.encode(messageFilter, StandardCharsets.UTF_8))
        ));
    }

    /** Verifies that absent optional filters produce no extra report-server query parameters. */
    @Test
    void testGetSearchTermMatchesInFilteredLogsWithoutOptionalFilters() throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        String reportPath = "/v1/reports/" + REPORT_ID + "/logs/search";

        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo(reportPath))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(List.of()))));

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/report/logs/search",
                studyUuid, firstRootNetworkUuid, rootNodeUuid)
                .param("reportId", REPORT_ID.toString())
                .param("searchTerm", "French")
                .param("pageSize", "10"))
            .andExpect(status().isOk());

        ReportLogSearchWireMockVerifier.verifyGetRequest(wireMockServer, reportPath, Map.of(
            "searchTerm", List.of("French"),
            "pageSize", List.of("10")
        ));
    }

    private UUID createStudyWithDuplicateCase(String userId, UUID caseUuid) throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(userId, null, caseUuid.toString());
        setupCreateParametersStubs();
        UUID stubDisableCaseExpirationClonedId = wireMockStubs.caseServer.stubDisableCaseExpiration(CLONED_CASE_UUID_STRING);
        UUID stubDuplicateCaseId = wireMockStubs.caseServer.stubDuplicateCaseWithBody(CASE_UUID_STRING, mapper.writeValueAsString(CLONED_CASE_UUID));

        CountDownLatch countDownLatch = new CountDownLatch(1);
        // When duplicateCase=true, the network is imported with the cloned case UUID, not the original one
        UUID postNetworkStubId = wireMockStubs.networkConversionServer
            .stubImportNetworkWithPostAction(CLONED_CASE_UUID_STRING, FIRST_VARIANT_ID, NETWORK_INFOS, "UCTE", countDownLatch);

        MvcResult result = mockMvc.perform(post("/v1/studies/cases/{caseUuid}", caseUuid)
                .param("duplicateCase", "true")
                .param(CASE_FORMAT, "UCTE")
                )
            .andExpect(status().isOk())
            .andReturn();
        String resultAsString = result.getResponse().getContentAsString();
        BasicStudyInfos infos = mapper.readValue(resultAsString, BasicStudyInfos.class);
        UUID studyUuid = infos.getId();

        countDownLatch.await();

        assertStudyCreation(studyUuid, userId);

        // Verify HTTP requests
        // note: it's a new case UUID
        wireMockStubs.networkConversionServer.verifyImportNetwork(postNetworkStubId, CLONED_CASE_UUID_STRING, FIRST_VARIANT_ID);
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(1, 9, 1, 1, 1);
        wireMockStubs.caseServer.verifyDuplicateCase(stubDuplicateCaseId, caseUuid.toString());
        wireMockStubs.caseServer.verifyDisableCaseExpiration(stubDisableCaseExpirationClonedId, CLONED_CASE_UUID_STRING);
        return studyUuid;
    }

    @Test
    void testGetNullNetwork() {
        // just for test coverage
        assertNull(networkService.getNetwork(UUID.randomUUID(), PreloadingStrategy.COLLECTION, null));
    }

    @Test
    void testCreateStudyWithErrorDuringCaseImport() throws Exception {
        String userId = "userId";
        CountDownLatch countDownLatch = new CountDownLatch(1);
        UUID stubPostNetworkServerErrorId = wireMockStubs.networkConversionServer.stubImportNetworkWithServerError(CASE_UUID_CAUSING_IMPORT_ERROR, FIRST_VARIANT_ID, countDownLatch);
        UUID stubCaseExistsId = wireMockStubs.caseServer.stubCaseExists(CASE_UUID_CAUSING_IMPORT_ERROR, true);

        mockMvc.perform(post("/v1/studies/cases/{caseUuid}", CASE_UUID_CAUSING_IMPORT_ERROR)

                .param(CASE_FORMAT, "UCTE"))
            .andExpect(status().isOk());

        countDownLatch.await();

        // assert that the broker message has been sent a study creation request message
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, "study.update");

        MessageHeaders headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_CREATION_STARTED, headers.get(HEADER_UPDATE_TYPE));

        message = TestUtils.receiveStudyUpdate(output, "study.update");

        headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_CREATION_FINISHED, headers.get(HEADER_UPDATE_TYPE));

        MvcResult mvcResult = mockMvc.perform(get("/v1/study_creation_requests")).andExpectAll(
                status().isOk(),
                content().contentType(MediaType.APPLICATION_JSON))
            .andReturn();

        String resultAsString = mvcResult.getResponse().getContentAsString();
        List<BasicStudyInfos> bsiListResult = mapper.readValue(resultAsString, new TypeReference<>() { });

        assertEquals(List.of(), bsiListResult);

        wireMockStubs.caseServer.verifyCaseExists(stubCaseExistsId, CASE_UUID_CAUSING_IMPORT_ERROR);
        wireMockStubs.networkConversionServer.verifyImportNetwork(stubPostNetworkServerErrorId, CASE_UUID_CAUSING_IMPORT_ERROR, FIRST_VARIANT_ID);
    }

    @Test
    void testCreateStudyCreationFailedWithoutErrorMessage() throws Exception {
        String userId = "userId";
        CountDownLatch countDownLatch = new CountDownLatch(1);
        UUID stubPostNetworkConversionErrorId = wireMockStubs.networkConversionServer.stubImportNetworkWithError(CASE_UUID_CAUSING_CONVERSION_ERROR, FIRST_VARIANT_ID, null, countDownLatch);
        UUID stubCaseExistsId = wireMockStubs.caseServer.stubCaseExists(CASE_UUID_CAUSING_CONVERSION_ERROR, true);

        mockMvc.perform(post("/v1/studies/cases/{caseUuid}", CASE_UUID_CAUSING_CONVERSION_ERROR)

                .param(CASE_FORMAT, "XIIDM"))
            .andExpect(status().isOk());

        countDownLatch.await();

        // assert that the broker message has been sent a study creation request message
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, "study.update");
        MessageHeaders headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_CREATION_STARTED, headers.get(HEADER_UPDATE_TYPE));

        // checks that the error message has a default value set
        message = TestUtils.receiveStudyUpdate(output, "study.update");
        headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_CREATION_FINISHED, headers.get(HEADER_UPDATE_TYPE));
        assertEquals(DEFAULT_ERROR_MESSAGE, headers.get(NotificationService.HEADER_ERROR));

        wireMockStubs.caseServer.verifyCaseExists(stubCaseExistsId, CASE_UUID_CAUSING_CONVERSION_ERROR);
        wireMockStubs.networkConversionServer.verifyImportNetwork(stubPostNetworkConversionErrorId, CASE_UUID_CAUSING_CONVERSION_ERROR, FIRST_VARIANT_ID);
    }

    @Test
    void testCreateStudyWithErrorDuringStudyCreation() throws Exception {
        String userId = "userId";
        CountDownLatch countDownLatch = new CountDownLatch(1);
        UUID stubPostNetworkConversionErrorId = wireMockStubs.networkConversionServer.stubImportNetworkWithError(CASE_UUID_CAUSING_STUDY_CREATION_ERROR, FIRST_VARIANT_ID, STUDY_CREATION_ERROR_MESSAGE,
                countDownLatch);
        UUID stubCaseExistsId = wireMockStubs.caseServer.stubCaseExists(CASE_UUID_CAUSING_STUDY_CREATION_ERROR, true);

        mockMvc.perform(post("/v1/studies/cases/{caseUuid}", CASE_UUID_CAUSING_STUDY_CREATION_ERROR)

                .param(CASE_FORMAT, "UCTE"))
            .andExpect(status().isOk());

        countDownLatch.await();

        // assert that the broker message has been sent a study creation request message
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, "study.update");
        MessageHeaders headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_CREATION_STARTED, headers.get(HEADER_UPDATE_TYPE));

        // study error message
        message = TestUtils.receiveStudyUpdate(output, "study.update");
        headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_CREATION_FINISHED, headers.get(HEADER_UPDATE_TYPE));
        assertEquals(STUDY_CREATION_ERROR_MESSAGE, headers.get(NotificationService.HEADER_ERROR));

        wireMockStubs.caseServer.verifyCaseExists(stubCaseExistsId, CASE_UUID_CAUSING_STUDY_CREATION_ERROR);
        wireMockStubs.networkConversionServer.verifyImportNetwork(stubPostNetworkConversionErrorId, CASE_UUID_CAUSING_STUDY_CREATION_ERROR, FIRST_VARIANT_ID);
    }

    @SuppressWarnings({"java:S1481", "java:S1854"}) //TODO found better way to test json result that Sonar wouldn't flag because of unused/useless local variables
    @Test
    void testGetStudyCreationRequests() throws Exception {
        MvcResult mvcResult;
        String resultAsString;
        CountDownLatch countDownLatch = new CountDownLatch(1);

        CreateStudyStubs createStudyStubs = setupCreateStudyStubs("userId", USER_DEFAULT_PROFILE_JSON, NEW_STUDY_CASE_UUID);
        setupCreateParametersStubs();

        UUID postNetworkStubId = wireMockStubs.networkConversionServer
            .stubImportNetworkWithPostAction(NEW_STUDY_CASE_UUID, FIRST_VARIANT_ID, NETWORK_INFOS, "UCTE", countDownLatch);
        UUID stubDisableCaseExpirationId = wireMockStubs.caseServer.stubDisableCaseExpiration(NEW_STUDY_CASE_UUID);

        mvcResult = mockMvc.perform(get("/v1/study_creation_requests")).andExpectAll(
                status().isOk(),
                content().contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        resultAsString = mvcResult.getResponse().getContentAsString();
        List<BasicStudyInfos> bsiListResult = mapper.readValue(resultAsString, new TypeReference<>() { });

        // once we checked study creation requests, we can countDown latch to trigger study creation request
        countDownLatch.countDown();

        // drop the broker message for study creation request (creation)
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        // drop the broker message for study creation
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination, TIMEOUT * 3);
        // drop the broker message for node creation
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        // drop the broker message for study creation request (deletion)
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);

        mvcResult = mockMvc.perform(get("/v1/study_creation_requests")).andExpectAll(
                status().isOk(),
                content().contentType(MediaType.APPLICATION_JSON))
            .andReturn();

        resultAsString = mvcResult.getResponse().getContentAsString();
        bsiListResult = mapper.readValue(resultAsString, new TypeReference<>() { });

        assertEquals(List.of(), bsiListResult);

        List<CreatedStudyBasicInfos> csbiListResponse = studyService.getStudies();

        assertTrue(csbiListResponse.isEmpty());

        countDownLatch = new CountDownLatch(1);

        //insert a study
        mvcResult = mockMvc.perform(post("/v1/studies/cases/{caseUuid}", NEW_STUDY_CASE_UUID, "false")

                .param(CASE_FORMAT, "XIIDM"))
            .andExpect(status().isOk())
            .andReturn();
        resultAsString = mvcResult.getResponse().getContentAsString();

        BasicStudyInfos bsiResult = mapper.readValue(resultAsString, BasicStudyInfos.class);

        assertThat(bsiResult, createMatcherStudyBasicInfos(studyCreationRequestRepository.findAll().get(0).getId()));

        mvcResult = mockMvc.perform(get("/v1/study_creation_requests", NEW_STUDY_CASE_UUID, "false")
                ).andExpectAll(
                status().isOk(),
                content().contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        resultAsString = mvcResult.getResponse().getContentAsString();

        bsiListResult = mapper.readValue(resultAsString, new TypeReference<>() { });

        countDownLatch.countDown();

        // drop the broker message for study creation request (creation)
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        // drop the broker message for study creation
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination, TIMEOUT * 3);
        // drop the broker message for node creation
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        // drop the broker message for study creation request (deletion)
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);

        mvcResult = mockMvc.perform(get("/v1/study_creation_requests")
                ).andExpectAll(
                status().isOk(),
                content().contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        resultAsString = mvcResult.getResponse().getContentAsString();

        bsiListResult = mapper.readValue(resultAsString, new TypeReference<>() { });

        assertEquals(List.of(), bsiListResult);

        csbiListResponse = studyService.getStudies();

        assertFalse(csbiListResponse.isEmpty());

        // Verify HTTP requests were sent to remote services
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(1, 9, 1, 1, 1);
        wireMockStubs.caseServer.verifyDisableCaseExpiration(stubDisableCaseExpirationId, NEW_STUDY_CASE_UUID);
        wireMockStubs.networkConversionServer.verifyImportNetwork(postNetworkStubId, NEW_STUDY_CASE_UUID, FIRST_VARIANT_ID);
    }

    private void checkNodeAliasUpdateMessageReceived(UUID studyUuid) {
        Message<byte[]> messageStudyUpdate = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals("", new String(messageStudyUpdate.getPayload()));
        MessageHeaders headersStudyUpdate = messageStudyUpdate.getHeaders();
        assertEquals(studyUuid, headersStudyUpdate.get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.UPDATE_SPREADSHEET_NODE_ALIASES, headersStudyUpdate.get(NotificationService.HEADER_UPDATE_TYPE));
    }

    private void checkStudyMetadataUpdatedMessagesReceived() {
        // assert that the broker message has been sent for updating study type
        Message<byte[]> messageStudyUpdate = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals("", new String(messageStudyUpdate.getPayload()));
        MessageHeaders headersStudyUpdate = messageStudyUpdate.getHeaders();
        assertEquals(NotificationService.UPDATE_TYPE_STUDY_METADATA_UPDATED, headersStudyUpdate.get(NotificationService.HEADER_UPDATE_TYPE));
    }

    @Test
    @WithMockUser(username = NO_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultLoadflowUserHasNoParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(NO_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_NO_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();

        createStudy(NO_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(1, 9, 1, 1, 1);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultLoadflowUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFromNotFound(PROFILE_LOADFLOW_INVALID_PARAMETERS_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 6, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_LOADFLOW_INVALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultLoadflowUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFrom(PROFILE_LOADFLOW_VALID_PARAMETERS_UUID_STRING, DUPLICATED_LOADFLOW_PARAMS_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_LOADFLOW_VALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultSecurityAnalysisUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFromNotFound(PROFILE_SECURITY_ANALYSIS_INVALID_PARAMETERS_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 6, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_SECURITY_ANALYSIS_INVALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultSecurityAnalysisUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFrom(PROFILE_SECURITY_ANALYSIS_VALID_PARAMETERS_UUID_STRING, DUPLICATED_SECURITY_ANALYSIS_PARAMS_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_SECURITY_ANALYSIS_VALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultSensitivityAnalysisUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFromNotFound(PROFILE_SENSITIVITY_ANALYSIS_INVALID_PARAMETERS_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 6, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_SENSITIVITY_ANALYSIS_INVALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultSensitivityAnalysisUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFrom(PROFILE_SENSITIVITY_ANALYSIS_VALID_PARAMETERS_UUID_STRING, DUPLICATED_SENSITIVITY_ANALYSIS_PARAMS_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_SENSITIVITY_ANALYSIS_VALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultShortcircuitUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFromNotFound(PROFILE_SHORTCIRCUIT_INVALID_PARAMETERS_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 6, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_SHORTCIRCUIT_INVALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultShortcircuitUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFrom(PROFILE_SHORTCIRCUIT_VALID_PARAMETERS_UUID_STRING, DUPLICATED_SHORTCIRCUIT_PARAMS_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_SHORTCIRCUIT_VALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultSpreadsheetConfigCollectionUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        UUID stubSpreadsheetConfigDuplicateFromNotFoundId = wireMockStubs.stubSpreadsheetConfigDuplicateFromNotFound(PROFILE_SPREADSHEET_CONFIG_COLLECTION_INVALID_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 1, 0, 1);
        wireMockStubs.verifySpreadsheetConfigDuplicateFrom(stubSpreadsheetConfigDuplicateFromNotFoundId, PROFILE_SPREADSHEET_CONFIG_COLLECTION_INVALID_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 5, 0, 1, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultSpreadsheetConfigCollectionUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        UUID stubSpreadsheetConfigDuplicateFromId = wireMockStubs.stubSpreadsheetConfigDuplicateFrom(PROFILE_SPREADSHEET_CONFIG_COLLECTION_VALID_UUID_STRING,
                DUPLICATED_SPREADSHEET_CONFIG_COLLECTION_UUID_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.verifySpreadsheetConfigDuplicateFrom(stubSpreadsheetConfigDuplicateFromId, PROFILE_SPREADSHEET_CONFIG_COLLECTION_VALID_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 5, 0, 1, 0);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultNetworkVisualizationsParametersUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        UUID stubNetworkVisualizationParamsDuplicateFromNotFoundId = wireMockStubs.stubNetworkVisualizationParamsDuplicateFromNotFound(PROFILE_NETWORK_VISUALIZATION_INVALID_PARAMETERS_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 1, 1);
        wireMockStubs.verifyNetworkVisualizationParamsDuplicateFrom(stubNetworkVisualizationParamsDuplicateFromNotFoundId, PROFILE_NETWORK_VISUALIZATION_INVALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 5, 1, 0, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultNetworkVisualizationsParametersUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        UUID stubNetworkVisualizationParamsDuplicateFromId = wireMockStubs.stubNetworkVisualizationParamsDuplicateFrom(PROFILE_NETWORK_VISUALIZATION_VALID_PARAMETERS_UUID_STRING,
                DUPLICATED_NETWORK_VISUALIZATION_PARAMS_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.verifyNetworkVisualizationParamsDuplicateFrom(stubNetworkVisualizationParamsDuplicateFromId, PROFILE_NETWORK_VISUALIZATION_VALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 5, 1, 0, 0);
    }

    @Test
    @WithMockUser(username = INVALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultVoltageInitUserHasInvalidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(INVALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_INVALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFromNotFound(PROFILE_VOLTAGE_INIT_INVALID_PARAMETERS_UUID_STRING);

        createStudy(INVALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(1, 5, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_VOLTAGE_INIT_INVALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    @Test
    @WithMockUser(username = VALID_PARAMS_IN_PROFILE_USER_ID)
    void testCreateStudyWithDefaultVoltageInitUserHasValidParamsInProfile() throws Exception {
        CreateStudyStubs createStudyStubs = setupCreateStudyStubs(VALID_PARAMS_IN_PROFILE_USER_ID, USER_PROFILE_VALID_PARAMS_JSON, CASE_UUID_STRING);
        setupCreateParametersStubs();
        DuplicateParameterStubs duplicateParameterStubs = setupDuplicateParametersStubs();
        wireMockStubs.computationServer.stubParametersDuplicateFrom(PROFILE_VOLTAGE_INIT_VALID_PARAMETERS_UUID_STRING, DUPLICATED_VOLTAGE_INIT_PARAMS_JSON);

        createStudy(VALID_PARAMS_IN_PROFILE_USER_ID, CASE_UUID);

        // order is important
        createStudyStubs.verify(wireMockStubs);
        verifyCreateParameters(0, 5, 0, 0, 1);
        wireMockStubs.computationServer.verifyParametersDuplicateFrom(PROFILE_VOLTAGE_INIT_VALID_PARAMETERS_UUID_STRING);
        duplicateParameterStubs.verify(wireMockStubs, computationServerStubs, 4, 1, 1, 0);
    }

    private void testDuplicateStudy(UUID study1Uuid, UUID rootNetworkUuid, String userId) throws Exception {
        RootNode rootNode = networkModificationTreeService.getStudyTree(study1Uuid, null);
        UUID modificationNodeUuid = rootNode.getChildren().get(0).getId();
        NetworkModificationNode node1 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID, "node1", userId);
        NetworkModificationNode node2 = createNetworkModificationNode(study1Uuid, modificationNodeUuid, VARIANT_ID_2, "node2", userId);

        // add modification on node "node1"
        String createTwoWindingsTransformerAttributes = "{\"type\":\"" + ModificationType.TWO_WINDINGS_TRANSFORMER_CREATION
                + "\",\"equipmentId\":\"2wtId\",\"equipmentName\":\"2wtName\",\"seriesResistance\":\"10\",\"seriesReactance\":\"10\",\"magnetizingConductance\":\"100\","
                        + "\"magnetizingSusceptance\":\"100\",\"ratedVoltage1\":\"480\",\"ratedVoltage2\":\"380\",\"voltageLevelId1\":\"CHOO5P6\",\"busOrBusbarSectionId1\":\"CHOO5P6_1\","
                                + "\"voltageLevelId2\":\"CHOO5P6\",\"busOrBusbarSectionId2\":\"CHOO5P6_1\"}";

        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node1.getId(), rootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createTwoWindingsTransformerAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateModelsStatusMessagesReceived(study1Uuid, node1.getId());
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node1.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        Pair<String, List<ModificationApplicationContext>> modificationBody = Pair.of(createTwoWindingsTransformerAttributes,
                List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkUuid, node1.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        // add modification on node "node2"
        String createLoadAttributes = "{\"type\":\"" + ModificationType.LOAD_CREATION
                + "\",\"loadId\":\"loadId1\",\"loadName\":\"loadName1\",\"loadType\":\"UNDEFINED\",\"activePower\":\"100.0\",\"reactivePower\":\"50.0\",\"voltageLevelId\":\"idVL1\","
                        + "\"busId\":\"idBus1\"}";

        wireMockStubs.stubNetworkModificationPost(mapper.writeValueAsString(new NetworkModificationsResult(List.of(UUID.randomUUID()), List.of(Optional.empty()))));
        mockMvc.perform(post(URI_NETWORK_MODIF, study1Uuid, node2.getId(), rootNetworkUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createLoadAttributes)
                )
            .andExpect(status().isOk());
        checkUpdateStatusMessagesReceived(study1Uuid, node2.getId(), output);
        checkEquipmentUpdatingFinishedMessagesReceived(study1Uuid, node2.getId());
        checkElementUpdatedMessageSent(study1Uuid, userId);
        modificationBody = Pair.of(createLoadAttributes, List.of(rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkUuid, node2.getId(), NETWORK_UUID)));
        wireMockStubs.verifyNetworkModificationPostWithVariant(getModificationContextJsonString(mapper, modificationBody));

        rootNetworkNodeInfoService.updateRootNetworkNode(node2.getId(), studyTestUtils.getOneRootNetworkUuid(study1Uuid),
            RootNetworkNodeInfo.builder()
                .securityAnalysisResultUuid(UUID.randomUUID())
                .sensitivityAnalysisResultUuid(UUID.randomUUID())
                .shortCircuitAnalysisResultUuid(UUID.randomUUID())
                .oneBusShortCircuitAnalysisResultUuid(UUID.randomUUID())
                .dynamicSimulationResultUuid(UUID.randomUUID())
                .dynamicSecurityAnalysisResultUuid(UUID.randomUUID())
                .dynamicMarginCalculationResultUuid(UUID.randomUUID())
                .voltageInitResultUuid(UUID.randomUUID())
                .stateEstimationResultUuid(UUID.randomUUID())
                .pccMinResultUuid(UUID.randomUUID())
                .pccMinResultUuid(UUID.randomUUID())
                .build()
        );

        // add node aliases to study
        List<NodeAlias> aliases = List.of(new NodeAlias(null, "alias1", null),
            new NodeAlias(node1.getId(), "alias2", "node1"),
            new NodeAlias(node2.getId(), "alias3", "node2"));
        mockMvc.perform(post("/v1/studies/{studyUuid}/node-aliases", study1Uuid)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectWriter.writeValueAsString(aliases))

        ).andExpect(status().isOk());
        checkNodeAliasUpdateMessageReceived(study1Uuid);
        checkElementUpdatedMessageSent(study1Uuid, userId);

        // duplicate the study
        StudyEntity duplicatedStudy = duplicateStudy(study1Uuid);
        assertNotEquals(study1Uuid, duplicatedStudy.getId());
        StudyEntity originalStudy = studyRepository.findById(study1Uuid).orElseThrow();
        assertEquals(originalStudy.isMonoRoot(), duplicatedStudy.isMonoRoot());

        // Verify node aliases on the duplicated study
        aliases = mapper.readValue(mockMvc.perform(get("/v1/studies/{studyUuid}/node-aliases", duplicatedStudy.getId())).andExpect(status().isOk()).andReturn()
            .getResponse()
            .getContentAsString(), new TypeReference<>() {
            });
        assertEquals(3, aliases.size());
        assertEquals("alias1", aliases.get(0).alias());
        assertNull(aliases.get(0).id());
        assertNull(aliases.get(0).name());
        assertEquals("alias2", aliases.get(1).alias());
        assertEquals("node1", aliases.get(1).name());
        assertEquals("alias3", aliases.get(2).alias());
        assertEquals("node2", aliases.get(2).name());

        // Verify that the network was cloned with only one variant
        List<VariantInfos> networkVariants = networkService.getNetworkVariants(CLONED_NETWORK_UUID);
        assertEquals(1, networkVariants.size(), "Network should be cloned with only one variant");

        //Test duplication from a non-existing source study
        mockMvc.perform(post(STUDIES_URL + "/{studyUuid}/duplicate", UUID.randomUUID())
                )
            .andExpect(status().isNotFound());
    }

    @Test
    void testDuplicateStudyWithParametersUuid() throws Exception {
        UUID study1Uuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        StudyEntity studyEntity = studyRepository.findById(study1Uuid).orElseThrow();
        studyEntity.setLoadFlowParametersUuid(UUID.randomUUID());
        studyEntity.setSecurityAnalysisParametersUuid(UUID.randomUUID());
        studyEntity.setDynamicSimulationParametersUuid(UUID.randomUUID());
        studyEntity.setDynamicSecurityAnalysisParametersUuid(UUID.randomUUID());
        studyEntity.setDynamicMarginCalculationParametersUuid(UUID.randomUUID());
        studyEntity.setVoltageInitParametersUuid(UUID.randomUUID());
        studyEntity.setSensitivityAnalysisParametersUuid(UUID.randomUUID());
        studyEntity.setStateEstimationParametersUuid(UUID.randomUUID());
        studyEntity.setPccMinParametersUuid(UUID.randomUUID());
        studyEntity.setNetworkVisualizationParametersUuid(UUID.randomUUID());
        studyEntity.setSpreadsheetConfigCollectionUuid(UUID.randomUUID());
        studyEntity.setWorkspacesConfigUuid(UUID.randomUUID());
        studyRepository.save(studyEntity);
        testDuplicateStudy(study1Uuid, firstRootNetworkUuid, "userId");
    }

    @Test
    void testDuplicateStudyWithoutParametersUuid() throws Exception {
        UUID study1Uuid = createStudyWithStubs("userId", CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);
        StudyEntity studyEntity = studyRepository.findById(study1Uuid).orElseThrow();
        studyEntity.setLoadFlowParametersUuid(null);
        studyEntity.setSecurityAnalysisParametersUuid(null);
        studyEntity.setDynamicSimulationParametersUuid(null);
        studyEntity.setDynamicSecurityAnalysisParametersUuid(null);
        studyEntity.setDynamicMarginCalculationParametersUuid(null);
        studyEntity.setVoltageInitParametersUuid(null);
        studyEntity.setSensitivityAnalysisParametersUuid(null);
        studyEntity.setStateEstimationParametersUuid(null);
        studyEntity.setPccMinParametersUuid(null);
        studyEntity.setNetworkVisualizationParametersUuid(null);
        studyEntity.setSpreadsheetConfigCollectionUuid(null);
        studyEntity.setWorkspacesConfigUuid(null);
        studyRepository.save(studyEntity);
        testDuplicateStudy(study1Uuid, firstRootNetworkUuid, "userId");
    }

    @Test
    void testDuplicateStudyWithErrorDuringCaseDuplication() throws Exception {
        UUID stubParametersDuplicateFromId = computationServerStubs.stubParametersDuplicateFromAny(mapper.writeValueAsString(UUID.randomUUID()));
        UUID stubSpreadsheetConfigDuplicateFromId = wireMockStubs.stubSpreadsheetConfigDuplicateFromAny(mapper.writeValueAsString(UUID.randomUUID()));
        UUID stubNetworkVisualizationParamsDuplicateFromId = wireMockStubs.stubNetworkVisualizationParamsDuplicateFromAny(DUPLICATED_NETWORK_VISUALIZATION_PARAMS_JSON);
        UUID stubWorkspacesConfigDuplicateFromId = wireMockStubs.stubWorkspacesConfigDuplicateFromAny(mapper.writeValueAsString(UUID.randomUUID()));

        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        StudyEntity studyEntity = studyRepository.findById(studyUuid).orElseThrow();
        studyRepository.save(studyEntity);

        doAnswer(invocation -> {
            throw new RuntimeException();
        }).when(caseService).duplicateCase(any(), any());

        String response = mockMvc.perform(post(STUDIES_URL + "/{studyUuid}/duplicate", studyUuid)
                .param(CASE_FORMAT, "XIIDM")
                )
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        String duplicatedStudyUuid = mapper.readValue(response, String.class);
        assertNotNull(TestUtils.receiveStudyUpdate(output, studyUpdateDestination));

        assertTrue(studyRepository.findById(UUID.fromString(duplicatedStudyUuid)).isEmpty());

        //now case are duplicated after parameters, case import error does not prevent parameters from being duplicated
        computationServerStubs.verifyParametersDuplicateFromAny(stubParametersDuplicateFromId, 10);
        wireMockStubs.verifyNetworkVisualizationParamsDuplicateFrom(stubNetworkVisualizationParamsDuplicateFromId, studyEntity.getNetworkVisualizationParametersUuid().toString());
        wireMockStubs.verifySpreadsheetConfigDuplicateFrom(stubSpreadsheetConfigDuplicateFromId, studyEntity.getSpreadsheetConfigCollectionUuid().toString());
        wireMockStubs.verifyWorkspacesConfigDuplicateFromAny(stubWorkspacesConfigDuplicateFromId, 1);
    }

    private StudyEntity duplicateStudy(UUID studyUuid) throws Exception {
        // Network reindex stubs - using scenarios for stateful behavior
        UUID stubReindexAllId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/networks/.*/reindex-all"))
            .inScenario("reindex")
            .whenScenarioStateIs(Scenario.STARTED)
            .willSetStateTo("indexed")
            .willReturn(WireMock.ok())).getId();
        UUID stubUuid = wireMockStubs.stubDuplicateModificationGroup();
        UUID stubRecreateReferencesUuid = wireMockStubs.stubCreateSharingLinks();
        UUID stubDuplicateCaseId = wireMockStubs.caseServer.stubDuplicateCaseWithBody(CASE_UUID_STRING, mapper.writeValueAsString(CLONED_CASE_UUID));
        UUID stubReportsDuplicateId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/reports/.*/duplicate"))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody(mapper.writeValueAsString(UUID.randomUUID())))).getId();

        computationServerStubs.stubParametersDuplicateFromAny(mapper.writeValueAsString(UUID.randomUUID()));
        UUID stubSpreadsheetConfigDuplicateFromId = wireMockStubs.stubSpreadsheetConfigDuplicateFromAny(mapper.writeValueAsString(UUID.randomUUID()));
        UUID stubNetworkVisualizationParamsDuplicateFromId = wireMockStubs.stubNetworkVisualizationParamsDuplicateFromAny(DUPLICATED_NETWORK_VISUALIZATION_PARAMS_JSON);
        UUID stubWorkspacesConfigDuplicateFromId = wireMockStubs.stubWorkspacesConfigDuplicateFromAny(mapper.writeValueAsString(UUID.randomUUID()));

        String response = mockMvc.perform(post(STUDIES_URL + "/{studyUuid}/duplicate", studyUuid)
                )
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String newUuid = mapper.readValue(response, String.class);
        StudyEntity sourceStudy = studyRepository.findById(studyUuid).orElseThrow();
        assertNotNull(TestUtils.receiveStudyUpdate(output, studyUpdateDestination));
        assertNotNull(TestUtils.receiveStudyUpdate(output, studyUpdateDestination));
        Message<byte[]> indexationStatusMessageOnGoing = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals(newUuid, indexationStatusMessageOnGoing.getHeaders().get(NotificationService.HEADER_STUDY_UUID).toString());
        assertEquals(NotificationService.UPDATE_TYPE_INDEXATION_STATUS, indexationStatusMessageOnGoing.getHeaders().get(HEADER_UPDATE_TYPE));
        assertEquals(RootNetworkIndexationStatus.INDEXING_ONGOING.name(), indexationStatusMessageOnGoing.getHeaders().get(NotificationService.HEADER_INDEXATION_STATUS));
        Message<byte[]> indexationStatusMessageDone = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals(newUuid, indexationStatusMessageDone.getHeaders().get(NotificationService.HEADER_STUDY_UUID).toString());
        assertEquals(NotificationService.UPDATE_TYPE_INDEXATION_STATUS, indexationStatusMessageDone.getHeaders().get(HEADER_UPDATE_TYPE));
        assertEquals(RootNetworkIndexationStatus.INDEXED.name(), indexationStatusMessageDone.getHeaders().get(NotificationService.HEADER_INDEXATION_STATUS));

        StudyEntity duplicatedStudy = studyRepository.findById(UUID.fromString(newUuid)).orElse(null);
        assertNotNull(duplicatedStudy);
        RootNode duplicatedRootNode = networkModificationTreeService.getStudyTree(UUID.fromString(newUuid), null);
        assertNotNull(duplicatedRootNode);

        //Check tree node has been duplicated
        assertEquals(1, duplicatedRootNode.getChildren().size());
        NetworkModificationNode duplicatedModificationNode = (NetworkModificationNode) duplicatedRootNode.getChildren().get(0);
        assertEquals(2, duplicatedModificationNode.getChildren().size());

        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(0)).getLoadFlowResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(0)).getSecurityAnalysisResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(0)).getSensitivityAnalysisResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(0)).getStateEstimationResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(0)).getPccMinResultUuid());

        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(1)).getLoadFlowResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(1)).getSecurityAnalysisResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(1)).getSensitivityAnalysisResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(1)).getStateEstimationResultUuid());
        assertNull(((NetworkModificationNode) duplicatedModificationNode.getChildren().get(1)).getPccMinResultUuid());

        //Check requests to duplicate modification groups has been emitted (3 nodes)
        wireMockStubs.verifyDuplicateModificationGroup(stubUuid, 3);
        wireMockStubs.verifyCreateSharingLinks(stubRecreateReferencesUuid, 3);

        if (sourceStudy.getSecurityAnalysisParametersUuid() == null) {
            // if we don't have a securityAnalysisParametersUuid we don't call the security-analysis-server to duplicate them
            assertNull(duplicatedStudy.getSecurityAnalysisParametersUuid());
        } else {
            // else we call the security-analysis-server to duplicate them
            assertNotNull(duplicatedStudy.getSecurityAnalysisParametersUuid());
        }
        if (sourceStudy.getVoltageInitParametersUuid() == null) {
            assertNull(duplicatedStudy.getVoltageInitParametersUuid());
        } else {
            assertNotNull(duplicatedStudy.getVoltageInitParametersUuid());
        }
        if (sourceStudy.getSensitivityAnalysisParametersUuid() == null) {
            assertNull(duplicatedStudy.getSensitivityAnalysisParametersUuid());
        } else {
            assertNotNull(duplicatedStudy.getSensitivityAnalysisParametersUuid());
        }
        if (sourceStudy.getLoadFlowParametersUuid() != null) {
            assertNotNull(duplicatedStudy.getLoadFlowParametersUuid());
        }
        if (sourceStudy.getNetworkVisualizationParametersUuid() == null) {
            assertNull(duplicatedStudy.getNetworkVisualizationParametersUuid());
        } else {
            assertNotNull(duplicatedStudy.getNetworkVisualizationParametersUuid());
        }
        if (sourceStudy.getShortCircuitParametersUuid() == null) {
            assertNull(duplicatedStudy.getShortCircuitParametersUuid());
        } else {
            assertNotNull(duplicatedStudy.getShortCircuitParametersUuid());
        }
        if (sourceStudy.getStateEstimationParametersUuid() == null) {
            assertNull(duplicatedStudy.getStateEstimationParametersUuid());
        } else {
            assertNotNull(duplicatedStudy.getStateEstimationParametersUuid());
        }
        if (sourceStudy.getPccMinParametersUuid() == null) {
            assertNull(duplicatedStudy.getPccMinParametersUuid());
        } else {
            assertNotNull(duplicatedStudy.getPccMinParametersUuid());
        }
        if (sourceStudy.getSpreadsheetConfigCollectionUuid() == null) {
            assertNull(duplicatedStudy.getSpreadsheetConfigCollectionUuid());
        } else {
            assertNotNull(duplicatedStudy.getSpreadsheetConfigCollectionUuid());
        }
        if (sourceStudy.getWorkspacesConfigUuid() == null) {
            assertNull(duplicatedStudy.getWorkspacesConfigUuid());
        } else {
            assertNotNull(duplicatedStudy.getWorkspacesConfigUuid());
        }

        // Verify HTTP requests
        RootNetworkEntity rootNetworkEntity = studyTestUtils.getOneRootNetwork(duplicatedStudy.getId());
        wireMockStubs.verifyReindexAll(stubReindexAllId, rootNetworkEntity.getNetworkUuid().toString());
        wireMockStubs.caseServer.verifyDuplicateCase(stubDuplicateCaseId, CASE_UUID_STRING, "false");
        if (sourceStudy.getVoltageInitParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getVoltageInitParametersUuid().toString());
        }
        if (sourceStudy.getLoadFlowParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getLoadFlowParametersUuid().toString());
        }
        if (sourceStudy.getShortCircuitParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getShortCircuitParametersUuid().toString());
        }
        if (sourceStudy.getSecurityAnalysisParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getSecurityAnalysisParametersUuid().toString());
        }
        if (sourceStudy.getDynamicSimulationParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getDynamicSimulationParametersUuid().toString());
        }
        if (sourceStudy.getDynamicSecurityAnalysisParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getDynamicSecurityAnalysisParametersUuid().toString());
        }
        if (sourceStudy.getDynamicMarginCalculationParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getDynamicMarginCalculationParametersUuid().toString());
        }
        if (sourceStudy.getSensitivityAnalysisParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getSensitivityAnalysisParametersUuid().toString());
        }
        if (sourceStudy.getNetworkVisualizationParametersUuid() != null) {
            wireMockStubs.verifyNetworkVisualizationParamsDuplicateFrom(stubNetworkVisualizationParamsDuplicateFromId, sourceStudy.getNetworkVisualizationParametersUuid().toString());
        }
        if (sourceStudy.getStateEstimationParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getStateEstimationParametersUuid().toString());
        }
        if (sourceStudy.getPccMinParametersUuid() != null) {
            wireMockStubs.computationServer.verifyParametersDuplicateFrom(sourceStudy.getPccMinParametersUuid().toString());
        }
        if (sourceStudy.getSpreadsheetConfigCollectionUuid() != null) {
            wireMockStubs.verifySpreadsheetConfigDuplicateFrom(stubSpreadsheetConfigDuplicateFromId, sourceStudy.getSpreadsheetConfigCollectionUuid().toString());
        }
        if (sourceStudy.getWorkspacesConfigUuid() != null) {
            wireMockStubs.verifyWorkspacesConfigDuplicateFromAny(stubWorkspacesConfigDuplicateFromId, 1);
        }
        wireMockStubs.verifyReportsDuplicate(stubReportsDuplicateId);

        return duplicatedStudy;
    }

    @Test
    void reindexRootNetworkTest() throws Exception {
        // Network reindex stubs - using scenarios for stateful behavior
        // NOT_EXISTING_NETWORK always returns 404
        UUID stubReindexAllNotFoundId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo("/v1/networks/" + NOT_EXISTING_NETWORK_UUID + "/reindex-all"))
            .willReturn(WireMock.notFound())).getId();
        // First reindex call returns 200 and transitions to "indexed" state
        UUID stubReindexAllId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/networks/.*/reindex-all"))
            .atPriority(10)
            .inScenario("reindex")
            .whenScenarioStateIs(Scenario.STARTED)
            .willSetStateTo("indexed")
            .willReturn(WireMock.ok())).getId();
        // Subsequent reindex calls return 500 (server error)
        UUID stubReindexAllErrorId = wireMockServer.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/networks/.*/reindex-all"))
            .atPriority(10)
            .inScenario("reindex")
            .whenScenarioStateIs("indexed")
            .willReturn(WireMock.serverError())).getId();

        // Indexed equipments stubs - using scenarios for stateful behavior
        // NOT_EXISTING_NETWORK always returns 404
        UUID stubIndexedEquipmentsNotFoundId = wireMockServer.stubFor(WireMock.head(WireMock.urlPathEqualTo("/v1/networks/" + NOT_EXISTING_NETWORK_UUID + "/indexed-equipments"))
            .willReturn(WireMock.notFound())).getId();
        // Before reindex: return 204 (no content = not indexed)
        UUID stubIndexedEquipmentsNoContentId = wireMockServer.stubFor(WireMock.head(WireMock.urlPathMatching("/v1/networks/.*/indexed-equipments"))
            .atPriority(10)
            .inScenario("reindex")
            .whenScenarioStateIs(Scenario.STARTED)
            .willReturn(WireMock.noContent())).getId();
        // After reindex: return 200 (ok = indexed)
        UUID stubIndexedEquipmentsId = wireMockServer.stubFor(WireMock.head(WireMock.urlPathMatching("/v1/networks/.*/indexed-equipments"))
            .atPriority(10)
            .inScenario("reindex")
            .whenScenarioStateIs("indexed")
            .willReturn(WireMock.ok())).getId();

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/reindex-all", UUID.randomUUID(), UUID.randomUUID()))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/indexation/status", UUID.randomUUID(), UUID.randomUUID()))
            .andExpectAll(status().isNotFound());

        UUID notExistingNetworkStudyUuid = createStudyWithStubs("userId", NOT_EXISTING_NETWORK_CASE_UUID, NOT_EXISTING_NETWORK_INFOS);
        UUID notExistingNetworkRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(notExistingNetworkStudyUuid);

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/reindex-all", notExistingNetworkStudyUuid, notExistingNetworkRootNetworkUuid))
            .andExpect(status().isNotFound());
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);

        wireMockStubs.verifyReindexAll(stubReindexAllNotFoundId, NOT_EXISTING_NETWORK_UUID.toString());

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/indexation/status", notExistingNetworkStudyUuid, notExistingNetworkRootNetworkUuid))
            .andExpectAll(status().isNotFound());

        wireMockStubs.verifyIndexedEquipments(stubIndexedEquipmentsNotFoundId, NOT_EXISTING_NETWORK_UUID.toString());

        UUID study1Uuid = createStudyWithStubs("userId", CASE_UUID);
        UUID study1RootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(study1Uuid);

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/indexation/status", study1Uuid, study1RootNetworkUuid))
            .andExpectAll(status().isOk(),
                content().string("NOT_INDEXED"));
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);

        wireMockStubs.verifyIndexedEquipments(stubIndexedEquipmentsNoContentId, NETWORK_UUID_STRING);

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/reindex-all", study1Uuid, study1RootNetworkUuid))
            .andExpect(status().isOk());

        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        Message<byte[]> indexationStatusMessageDone = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals(study1Uuid, indexationStatusMessageDone.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(NotificationService.UPDATE_TYPE_INDEXATION_STATUS, indexationStatusMessageDone.getHeaders().get(HEADER_UPDATE_TYPE));
        wireMockStubs.verifyReindexAll(stubReindexAllId, NETWORK_UUID_STRING);

        mockMvc.perform(get("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/indexation/status", study1Uuid, study1RootNetworkUuid))
            .andExpectAll(status().isOk(),
                content().string("INDEXED"));

        wireMockStubs.verifyIndexedEquipments(stubIndexedEquipmentsId, NETWORK_UUID_STRING);

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/reindex-all", study1Uuid, study1RootNetworkUuid))
            .andExpect(status().is5xxServerError());
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        TestUtils.receiveStudyUpdate(output, studyUpdateDestination);

        wireMockStubs.verifyReindexAll(stubReindexAllErrorId, NETWORK_UUID_STRING);
    }

    @Test
    void testExportNetworkSuccess() throws Exception {

        String userId = "userId";
        String description = "description";
        String fileName = "myFileName";

        UUID directoryUuid = UUID.randomUUID();
        UUID exportUuid = UUID.randomUUID();

        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID nodeUuid = getRootNodeUuid(studyUuid);

        wireMockStubs.directoryServer.stubCheckPermission(List.of(), directoryUuid, userId, PermissionType.WRITE, false, HttpStatus.OK.value());
        wireMockStubs.directoryServer.stubElementExists(directoryUuid, fileName, DirectoryService.CASE, HttpStatus.NO_CONTENT.value());
        wireMockStubs.networkConversionServer.stubExportNetwork(NETWORK_UUID, fileName, mapper.writeValueAsString(exportUuid), HttpStatus.OK.value());

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
            studyUuid, firstRootNetworkUuid, nodeUuid, "XIIDM")
            .param("fileName", fileName)
            .param("exportToGridExplore", Boolean.TRUE.toString())
            .param("parentDirectoryUuid", directoryUuid.toString())
            .param("description", description)
            ).andExpect(status().isOk());

        wireMockStubs.directoryServer.verifyCheckPermission(List.of(), directoryUuid, PermissionType.WRITE, false);
        wireMockStubs.directoryServer.verifyElementExists(directoryUuid, fileName, DirectoryService.CASE);
        wireMockStubs.networkConversionServer.verifyExportNetwork(NETWORK_UUID, fileName);
    }

    @Test
    void testExportNetworkFailCaseExists() throws Exception {

        String description = "description";
        String fileName = "myFileName";
        UUID directoryUuid = UUID.randomUUID();
        String userId = "userId";

        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);

        UUID nodeUuid = getRootNodeUuid(studyUuid);

        wireMockStubs.directoryServer.stubCheckPermission(List.of(), directoryUuid, userId, PermissionType.WRITE, false, HttpStatus.OK.value());
        wireMockStubs.directoryServer.stubElementExists(directoryUuid, fileName, DirectoryService.CASE, HttpStatus.OK.value());

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
            studyUuid, firstRootNetworkUuid, nodeUuid, "XIIDM")
            .param("fileName", fileName)
            .param("exportToGridExplore", Boolean.TRUE.toString())
            .param("parentDirectoryUuid", directoryUuid.toString())
            .param("description", description)
            ).andExpect(status().isInternalServerError());

        wireMockStubs.directoryServer.verifyCheckPermission(List.of(), directoryUuid, PermissionType.WRITE, false);
        wireMockStubs.directoryServer.verifyElementExists(directoryUuid, fileName, DirectoryService.CASE);
    }

    @Test
    void testExportNetworkFailNoPermissions() throws Exception {

        String description = "description";
        String fileName = "myFileName";
        UUID directoryUuid = UUID.randomUUID();
        String userId = "userId";

        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);

        UUID nodeUuid = getRootNodeUuid(studyUuid);

        wireMockStubs.directoryServer.stubCheckPermission(List.of(), directoryUuid, userId, PermissionType.WRITE, false, HttpStatus.INTERNAL_SERVER_ERROR.value());

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
            studyUuid, firstRootNetworkUuid, nodeUuid, "XIIDM")
            .param("fileName", fileName)
            .param("exportToGridExplore", Boolean.TRUE.toString())
            .param("parentDirectoryUuid", directoryUuid.toString())
            .param("description", description)
            ).andExpect(status().isInternalServerError());

        wireMockStubs.directoryServer.verifyCheckPermission(List.of(), directoryUuid, PermissionType.WRITE, false);
    }

    @Test
    void testExportNetworkSuccessWithCasesQuota() throws Exception {
        String userId = "userId";
        String fileName = "myFileName";
        UUID directoryUuid = UUID.randomUUID();
        UUID exportUuid = UUID.randomUUID();

        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID nodeUuid = getRootNodeUuid(studyUuid);

        wireMockStubs.userAdminServer.stubGetUserQuotaState(userId, "{\"CASES\":{\"current\":0,\"max\":5}}");
        wireMockStubs.userAdminServer.stubGetCasesAlertThreshold(90);
        wireMockStubs.directoryServer.stubGetUserCasesCount(userId, 4);
        wireMockStubs.directoryServer.stubCheckPermission(List.of(), directoryUuid, userId, PermissionType.WRITE, false, HttpStatus.OK.value());
        wireMockStubs.directoryServer.stubElementExists(directoryUuid, fileName, DirectoryService.CASE, HttpStatus.NO_CONTENT.value());
        wireMockStubs.networkConversionServer.stubExportNetwork(NETWORK_UUID, fileName, mapper.writeValueAsString(exportUuid), HttpStatus.OK.value());

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
            studyUuid, firstRootNetworkUuid, nodeUuid, "XIIDM")
            .param("fileName", fileName)
            .param("exportToGridExplore", Boolean.TRUE.toString())
            .param("parentDirectoryUuid", directoryUuid.toString())
            ).andExpect(status().isOk());

        wireMockStubs.userAdminServer.verifyGetUserQuotaState(userId);
        wireMockStubs.userAdminServer.verifyGetCasesAlertThreshold();
        wireMockStubs.directoryServer.verifyGetUserCasesCount(userId);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(), directoryUuid, PermissionType.WRITE, false);
        wireMockStubs.directoryServer.verifyElementExists(directoryUuid, fileName, DirectoryService.CASE);
        wireMockStubs.networkConversionServer.verifyExportNetwork(NETWORK_UUID, fileName);

        // 5th case out of 5 ==> 100% >= 90% threshold
        var mess = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertNotNull(mess);
        assertEquals(NotificationService.STUDY_ALERT, mess.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(studyUuid, mess.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        StudyAlert alert = mapper.readValue(new String(mess.getPayload()), StudyAlert.class);
        assertEquals(AlertLevel.WARNING, alert.alertLevel());
        assertEquals("CASES_ALERT_THRESHOLD", alert.messageId());
        assertEquals(Map.of("userUsagePercentage", "100", "casesCount", "5"), alert.attributes());
    }

    @Test
    void testExportNetworkCasesAlertThresholdReached() throws Exception {
        String userId = "userId";
        String fileName = "myFileName";
        UUID directoryUuid = UUID.randomUUID();
        UUID exportUuid = UUID.randomUUID();

        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID nodeUuid = getRootNodeUuid(studyUuid);

        // 3 existing cases + the exported one = 4/5 = 80% which equals the threshold, but is still below the max
        wireMockStubs.userAdminServer.stubGetUserQuotaState(userId, "{\"CASES\":{\"current\":0,\"max\":5}}");
        wireMockStubs.userAdminServer.stubGetCasesAlertThreshold(80);
        wireMockStubs.directoryServer.stubGetUserCasesCount(userId, 3);
        wireMockStubs.directoryServer.stubCheckPermission(List.of(), directoryUuid, userId, PermissionType.WRITE, false, HttpStatus.OK.value());
        wireMockStubs.directoryServer.stubElementExists(directoryUuid, fileName, DirectoryService.CASE, HttpStatus.NO_CONTENT.value());
        wireMockStubs.networkConversionServer.stubExportNetwork(NETWORK_UUID, fileName, mapper.writeValueAsString(exportUuid), HttpStatus.OK.value());

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
            studyUuid, firstRootNetworkUuid, nodeUuid, "XIIDM")
            .param("fileName", fileName)
            .param("exportToGridExplore", Boolean.TRUE.toString())
            .param("parentDirectoryUuid", directoryUuid.toString())
            ).andExpect(status().isOk());

        wireMockStubs.userAdminServer.verifyGetUserQuotaState(userId);
        wireMockStubs.userAdminServer.verifyGetCasesAlertThreshold();
        wireMockStubs.directoryServer.verifyGetUserCasesCount(userId);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(), directoryUuid, PermissionType.WRITE, false);
        wireMockStubs.directoryServer.verifyElementExists(directoryUuid, fileName, DirectoryService.CASE);
        wireMockStubs.networkConversionServer.verifyExportNetwork(NETWORK_UUID, fileName);

        var mess = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertNotNull(mess);
        assertEquals(NotificationService.STUDY_ALERT, mess.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE));
        assertEquals(studyUuid, mess.getHeaders().get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(userId, mess.getHeaders().get(NotificationService.HEADER_USER_ID));
        StudyAlert alert = mapper.readValue(new String(mess.getPayload()), StudyAlert.class);
        assertEquals(AlertLevel.WARNING, alert.alertLevel());
        assertEquals("CASES_ALERT_THRESHOLD", alert.messageId());
        assertEquals(Map.of("userUsagePercentage", "80", "casesCount", "4"), alert.attributes());
    }

    @Test
    void testExportNetworkFailCasesQuotaExceeded() throws Exception {
        String userId = "userId";
        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID firstRootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID nodeUuid = getRootNodeUuid(studyUuid);

        wireMockStubs.userAdminServer.stubGetUserQuotaState(userId, "{\"CASES\":{\"current\":0,\"max\":5}}");
        wireMockStubs.directoryServer.stubGetUserCasesCount(userId, 5);

        mockMvc.perform(post("/v1/studies/{studyUuid}/root-networks/{rootNetworkUuid}/nodes/{nodeUuid}/export-network/{format}",
            studyUuid, firstRootNetworkUuid, nodeUuid, "XIIDM")
            .param("fileName", "myFileName")
            .param("exportToGridExplore", Boolean.TRUE.toString())
            .param("parentDirectoryUuid", UUID.randomUUID().toString())
            ).andExpect(status().isForbidden());

        wireMockStubs.userAdminServer.verifyGetUserQuotaState(userId);
        wireMockStubs.directoryServer.verifyGetUserCasesCount(userId);
    }

    @Test
    void testUpdateNameAndDescription() throws Exception {
        UUID studyUuid = createStudyWithStubs(USER_ID_HEADER, CASE_UUID);
        UUID nodeUuid = getRootNodeUuid(studyUuid);

        UUID modificationUuid = UUID.randomUUID();
        Map<String, Map<String, String>> metadata = Map.of(
                "message", Map.of("name", "newName", "description", "newDescription"));
        String metadataJson = mapper.writeValueAsString(metadata);

        UUID stubId = wireMockStubs.stubNetworkModificationUpdateNameAndDescription(modificationUuid.toString(), metadataJson);
        mockMvc.perform(put("/v1/studies/{studyUuid}/nodes/{nodeUuid}/network-modifications/{modificationUuid}/name-and-description",
                studyUuid, nodeUuid, modificationUuid)
                .content(metadataJson)
                )
                .andExpect(status().isOk());

        wireMockStubs.verifyNetworkModificationUpdateNameAndDescription(stubId, modificationUuid.toString(), metadataJson);
        TestUtils.receiveNetworkModificationUpdate(output, studyUpdateDestination, TIMEOUT);
    }
}
