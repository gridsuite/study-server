/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.studycontroller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.powsybl.commons.exceptions.UncheckedInterruptedException;
import com.powsybl.commons.report.ReportNode;
import com.powsybl.ws.commons.security.AllowAllAuthTestConfiguration;
import org.gridsuite.study.server.ContextConfigurationWithTestChannel;
import org.gridsuite.study.server.dto.ElementAttributes;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.caseimport.CaseImportReceiver;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.ModificationEmbeddable;
import org.gridsuite.study.server.repository.StudyCreationRequestEntity;
import org.gridsuite.study.server.repository.StudyCreationRequestRepository;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.CaseService;
import org.gridsuite.study.server.service.ConsumerService;
import org.gridsuite.study.server.service.DirectoryService;
import org.gridsuite.study.server.service.NetworkConversionService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.ReportService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.gridsuite.study.server.service.StudyConfigService;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.dynamicsecurityanalysis.DynamicSecurityAnalysisRestService;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationService;
import org.gridsuite.study.server.service.securityanalysis.SecurityAnalysisRestService;
import org.gridsuite.study.server.service.sensitivityanalysis.SensitivityAnalysisRestService;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitRestService;
import org.gridsuite.study.server.service.stateestimation.StateEstimationRestService;
import org.gridsuite.study.server.service.voltageinit.VoltageInitRestService;
import org.gridsuite.study.server.utils.TestUtils;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.gridsuite.study.server.utils.wiremock.WireMockStubs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.gridsuite.study.server.StudyConstants.CASE_FORMAT;
import static org.gridsuite.study.server.StudyConstants.DELIMITER;
import static org.gridsuite.study.server.StudyConstants.HEADER_EXPORT_INFOS;
import static org.gridsuite.study.server.StudyConstants.HEADER_IMPORT_PARAMETERS;
import static org.gridsuite.study.server.StudyConstants.HEADER_RECEIVER;
import static org.gridsuite.study.server.StudyConstants.HEADER_USER_ID;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_NETWORK_UUID;
import static org.gridsuite.study.server.notification.NotificationService.HEADER_UPDATE_TYPE;
import static org.gridsuite.study.server.service.NetworkModificationTreeService.FIRST_VARIANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */
@AutoConfigureMockMvc
@SpringBootTest
@DisableElasticsearch
@ContextConfigurationWithTestChannel
@Import(AllowAllAuthTestConfiguration.class)
@WithMockUser(username = "userId")
class StudyControllerCreationTest {
    private static final Logger LOGGER = LoggerFactory.getLogger(StudyControllerCreationTest.class);

    @Autowired
    private StudyRepository studyRepository;
    @MockitoSpyBean
    private CaseService caseService;
    @Autowired
    private NetworkConversionService networkConversionService;

    @MockitoSpyBean
    private DirectoryService directoryService;
    @MockitoSpyBean
    private StudyService studyService;
    @MockitoSpyBean
    private NetworkModificationService networkModificationService;
    @MockitoBean
    private ReportService reportService;

    // All these computation services need to be mocked because apps try to create default parameters for each computation app on study creation
    @MockitoBean
    private LoadFlowRestService loadFlowRestService;
    @MockitoBean
    private ShortCircuitRestService shortCircuitService;
    @MockitoBean
    private SecurityAnalysisRestService securityAnalysisService;
    @MockitoBean
    private SensitivityAnalysisRestService sensitivityAnalysisService;
    @MockitoBean
    private VoltageInitRestService voltageInitService;
    @MockitoBean
    private DynamicSecurityAnalysisRestService dynamicSecurityAnalysisRestService;
    @MockitoBean
    private StateEstimationRestService stateEstimationService;
    @MockitoBean
    private StudyConfigService studyConfigService;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private OutputDestination output;
    @Autowired
    private ConsumerService consumerService;

    private WireMockServer wireMockServer;
    private WireMockStubs wireMockStubs;

    //output destinations
    private final String studyUpdateDestination = "study.update";
    @Autowired
    private TestUtils testUtils;
    @Autowired
    private StudyCreationRequestRepository studyCreationRequestRepository;
    @Autowired
    private RootNetworkService rootNetworkService;
    @Autowired
    private NetworkModificationTreeService networkModificationTreeService;

    @BeforeEach
    void setUp() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockStubs = new WireMockStubs(wireMockServer);
        wireMockServer.start();

        caseService.setCaseServerBaseUri(wireMockServer.baseUrl());
        directoryService.setDirectoryServerServerBaseUri(wireMockServer.baseUrl());
        networkConversionService.setNetworkConversionServerBaseUri(wireMockServer.baseUrl());
    }

    @Test
    void testSendStudyCreationRequestWithCaseDuplication() throws Exception {
        UUID caseUuid = UUID.randomUUID();
        UUID duplicateCaseUuid = UUID.randomUUID();
        String caseFormat = "UCTE";
        String userId = "userId";

        doReturn(duplicateCaseUuid).when(caseService).duplicateCase(caseUuid, true);
        UUID caseExistsStub = wireMockStubs.caseServer.stubCaseExists(caseUuid.toString(), true);
        UUID importCaseStub = wireMockStubs.networkConversionServer.stubImportNetwork(duplicateCaseUuid.toString(), null, FIRST_VARIANT_ID, caseFormat);

        sendStudyCreationRequest(caseUuid, caseFormat, null, true);

        // assert that all http requests have been sent to remote services
        wireMockStubs.caseServer.verifyCaseExists(caseExistsStub, caseUuid.toString());
        wireMockStubs.networkConversionServer.verifyImportNetwork(importCaseStub, duplicateCaseUuid.toString(), FIRST_VARIANT_ID);

        UUID newStudyCreationRequestId = studyCreationRequestRepository.findAll().getFirst().getId();
        assertStudyCreationStartedMessageReceived(newStudyCreationRequestId, userId);
    }

    @Test
    void testSendStudyCreationRequestWithImportParameters() throws Exception {
        UUID caseUuid = UUID.randomUUID();
        Map<String, Object> importParameters = prepareImportParameters();
        String caseFormat = "UCTE";
        String userId = "userId";

        UUID caseExistsStub = wireMockStubs.caseServer.stubCaseExists(caseUuid.toString(), true);

        String importParametersAsJson = mapper.writeValueAsString(importParameters);
        UUID importCaseStub = wireMockStubs.networkConversionServer.stubImportNetwork(caseUuid.toString(), importParametersAsJson, FIRST_VARIANT_ID, caseFormat);

        sendStudyCreationRequest(caseUuid, caseFormat, importParameters, false);

        // assert that all http requests have been sent to remote services
        wireMockStubs.caseServer.verifyCaseExists(caseExistsStub, caseUuid.toString());
        wireMockStubs.networkConversionServer.verifyImportNetwork(importCaseStub, caseUuid.toString(), FIRST_VARIANT_ID, importParametersAsJson);

        UUID newStudyCreationRequestId = studyCreationRequestRepository.findAll().getFirst().getId();
        assertStudyCreationStartedMessageReceived(newStudyCreationRequestId, userId);
    }

    @Test
    void testConsumeCaseImportSucceededWithParameters() throws JsonProcessingException {
        UUID studyUuid = UUID.randomUUID();
        UUID caseUuid = UUID.randomUUID();
        String userId = "userId";

        // Import parameters to pass and check
        Map<String, Object> importParameters = prepareImportParameters();

        MessageHeaders messageHeaders = prepareMessageHeaders(studyUuid, userId, caseUuid, importParameters);

        // Need to insert studyCreationRequestEntity, otherwise study is deleted after being inserted
        studyCreationRequestRepository.save(new StudyCreationRequestEntity(studyUuid, "firstRootNetworkName"));

        UUID disableCaseExpirationStub = wireMockStubs.caseServer.stubDisableCaseExpiration(caseUuid.toString());
        // run consume case import succeeded
        consumerService.consumeCaseImportSucceeded().accept(MessageBuilder.createMessage("", messageHeaders));
        wireMockStubs.caseServer.verifyDisableCaseExpiration(disableCaseExpirationStub, caseUuid.toString());
        verifyMockCallsAfterStudyCreation();

        // check import parameters are saved
        StudyEntity studyEntity = studyRepository.findById(studyUuid).orElseThrow();
        UUID rootNetworkUUID = testUtils.getOneRootNetworkUuid(studyEntity.getId());

        Map<String, Object> expectedImportParameters = new HashMap<>();
        importParameters.forEach(expectedImportParameters::put);
        assertThat(rootNetworkService.getImportParameters(rootNetworkUUID)).usingRecursiveComparison().isEqualTo(expectedImportParameters);

        assertStudyCreationFinishedMessageReceived(studyUuid, userId);
        assertTrue(studyRepository.findById(studyUuid).isPresent());
    }

    @Test
    void testConsumeCaseImportSucceededWithLoadflowParametersAndModifications() throws JsonProcessingException {
        UUID studyUuid = UUID.randomUUID();
        UUID caseUuid = UUID.randomUUID();
        UUID loadflowParametersUuid = UUID.randomUUID();
        UUID duplicatedLoadflowParametersUuid = UUID.randomUUID();
        UUID sourceModificationUuid = UUID.randomUUID();
        String userId = "userId";
        List<ModificationInfo> modificationInfos = List.of(new ModificationInfo(sourceModificationUuid, "Initial description", true));
        CaseImportReceiver receiver = new CaseImportReceiver(studyUuid, null, caseUuid, caseUuid, UUID.randomUUID(), userId,
            System.nanoTime(), CaseImportAction.STUDY_CREATION);
        MessageHeaders messageHeaders = new MessageHeaders(Map.of(
            HEADER_USER_ID, userId,
            QUERY_PARAM_NETWORK_UUID, UUID.randomUUID().toString(),
            "networkId", "networkId",
            CASE_FORMAT, "UCTE",
            "caseName", "nameOfCase",
            HEADER_IMPORT_PARAMETERS, Map.of(),
            HEADER_RECEIVER, mapper.writeValueAsString(receiver)));
        studyCreationRequestRepository.save(new StudyCreationRequestEntity(studyUuid, "firstRootNetworkName",
            loadflowParametersUuid, modificationInfos.stream()
                .map(info -> new ModificationEmbeddable(info.modificationUuid(), info.description(), info.active())).toList()));
        doReturn(duplicatedLoadflowParametersUuid).when(loadFlowRestService).duplicateParameters(loadflowParametersUuid);
        doNothing().when(networkModificationService).initializeStudyModifications(studyUuid, modificationInfos, userId);
        UUID disableCaseExpirationStub = wireMockStubs.caseServer.stubDisableCaseExpiration(caseUuid.toString());

        consumerService.consumeCaseImportSucceeded().accept(MessageBuilder.createMessage("", messageHeaders));
        wireMockStubs.caseServer.verifyDisableCaseExpiration(disableCaseExpirationStub, caseUuid.toString());

        assertStudyCreationFinishedMessageReceived(studyUuid, userId);

        StudyEntity study = studyRepository.findById(studyUuid).orElseThrow();
        assertEquals(duplicatedLoadflowParametersUuid, study.getLoadFlowParametersUuid());
        verify(networkModificationService).initializeStudyModifications(studyUuid, modificationInfos, userId);
    }

    @Test
    void testConsumeCaseImportSucceededToGridExplore() throws JsonProcessingException {
        UUID studyUuid = UUID.randomUUID();
        UUID caseUuid = UUID.randomUUID();
        String userId = "userId";

        UUID directoryUuid = UUID.randomUUID();
        String fileName = "myFileName";
        String description = "myDescription";
        String exportFolder = "myFolder";
        NodeExportInfos nodeExport = new NodeExportInfos(true, directoryUuid, fileName, description);
        UUID exportUuid = UUID.randomUUID();

        Map<String, Object> importParameters = prepareImportParameters();
        MessageHeaders messageHeaders = prepareMessageHeaders(studyUuid, userId, caseUuid, importParameters, nodeExport, exportUuid);

        String exportInfosStr = messageHeaders.get(HEADER_EXPORT_INFOS, String.class);
        NodeExportInfos exportInfos = mapper.readValue(exportInfosStr, NodeExportInfos.class);
        assertEquals(exportInfos, nodeExport);

        UUID newCaseUuid = UUID.randomUUID();
        ElementAttributes elementAttributes = new ElementAttributes(newCaseUuid, nodeExport.fileName(), DirectoryService.CASE, userId, 0, nodeExport.description());
        String s3Key = exportFolder + DELIMITER + exportUuid + DELIMITER + fileName + ".zip";
        wireMockStubs.caseServer.stubCreateCase(s3Key, "application/zip", newCaseUuid);
        wireMockStubs.directoryServer.stubCreateElement(
            nodeExport,
            mapper.writeValueAsString(elementAttributes),
            userId);

        consumerService.createCase(s3Key, nodeExport, userId, "application/zip");
        wireMockStubs.caseServer.verifyCreateCase(exportFolder + DELIMITER + exportUuid + DELIMITER + fileName + ".zip", "application/zip");
        wireMockStubs.directoryServer.verifyCreateElement(mapper.writeValueAsString(elementAttributes), nodeExport.directoryUuid());
    }

    private void verifyMockCallsAfterStudyCreation() {
        verify(reportService, times(1)).sendReport(any(UUID.class), any(ReportNode.class));
        verify(loadFlowRestService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(shortCircuitService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(securityAnalysisService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(sensitivityAnalysisService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(voltageInitService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(dynamicSecurityAnalysisRestService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(stateEstimationService, times(1)).doCreateDefaultParameters(any(), any(), any(), any(), any());
        verify(studyConfigService, times(1)).createDefaultSpreadsheetConfigCollection(anyString(), any());
    }

    private void sendStudyCreationRequest(UUID caseUuid, String caseFormat, Map<String, Object> importParameters, boolean duplicateCase) throws Exception {
        mockMvc.perform(post("/v1/studies/cases/{caseUuid}", caseUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .param(CASE_FORMAT, caseFormat)
                .param("duplicateCase", String.valueOf(duplicateCase))
                .content(mapper.writeValueAsString(importParameters)))
            .andExpect(status().isOk());
    }

    private MessageHeaders prepareMessageHeaders(UUID studyUuid, String userId, UUID caseUuid, Map<String, Object> importParameters) throws JsonProcessingException {
        CaseImportReceiver receiver = new CaseImportReceiver(studyUuid, null, caseUuid, UUID.randomUUID(), UUID.randomUUID(), userId, System.nanoTime(), CaseImportAction.STUDY_CREATION);

        return new MessageHeaders(Map.of(
            HEADER_USER_ID, userId,
            QUERY_PARAM_NETWORK_UUID, UUID.randomUUID().toString(),
            "networkId", "networkId",
            CASE_FORMAT, "UCTE",
            "caseName", "nameOfCase",
            HEADER_IMPORT_PARAMETERS, importParameters,
            HEADER_RECEIVER, mapper.writeValueAsString(receiver)));
    }

    private MessageHeaders prepareMessageHeaders(UUID studyUuid, String userId, UUID caseUuid, Map<String, Object> importParameters,
                                                 NodeExportInfos exportInfos, UUID exportUuid) throws JsonProcessingException {
        CaseImportReceiver receiver = new CaseImportReceiver(studyUuid, null, caseUuid, UUID.randomUUID(), UUID.randomUUID(), userId, System.nanoTime(), CaseImportAction.STUDY_CREATION);

        return new MessageHeaders(Map.of(
            HEADER_USER_ID, userId,
            QUERY_PARAM_NETWORK_UUID, UUID.randomUUID().toString(),
            "networkId", "networkId",
            CASE_FORMAT, "XXIDM",
            "caseName", exportInfos.fileName(),
            HEADER_IMPORT_PARAMETERS, importParameters,
            HEADER_RECEIVER, mapper.writeValueAsString(receiver),
            HEADER_EXPORT_INFOS, mapper.writeValueAsString(exportInfos),
            "exportUuid", exportUuid.toString()));
    }

    private Map<String, Object> prepareImportParameters() {
        Map<String, Object> importParameters = new HashMap<>();
        ArrayList<String> randomListParam = new ArrayList<>();
        randomListParam.add("paramValue1");
        randomListParam.add("paramValue2");
        importParameters.put("param1", randomListParam);

        return importParameters;
    }

    private void assertStudyCreationStartedMessageReceived(UUID studyUuid, String userId) {
        assertStudyCreationMessageReceived(studyUuid, userId, NotificationService.UPDATE_TYPE_STUDY_CREATION_STARTED);
    }

    private void assertStudyCreationFinishedMessageReceived(UUID studyUuid, String userId) {
        assertStudyCreationMessageReceived(studyUuid, userId, NotificationService.UPDATE_TYPE_STUDY_CREATION_FINISHED);
    }

    private void assertStudyCreationMessageReceived(UUID studyUuid, String userId, String expectedUpdateType) {
        Message<byte[]> message = TestUtils.receiveStudyUpdate(output, studyUpdateDestination);
        assertEquals("", new String(message.getPayload()));
        MessageHeaders headers = message.getHeaders();
        assertEquals(userId, headers.get(HEADER_USER_ID));
        assertEquals(studyUuid, headers.get(NotificationService.HEADER_STUDY_UUID));
        assertEquals(expectedUpdateType, headers.get(HEADER_UPDATE_TYPE));
    }

    @AfterEach
    void tearDown() {
        studyRepository.findAll().forEach(s -> networkModificationTreeService.doDeleteTree(s.getId()));
        studyRepository.deleteAll();
        studyCreationRequestRepository.deleteAll();

        List<String> destinations = List.of(studyUpdateDestination);
        TestUtils.assertQueuesEmptyThenClear(destinations, output);

        try {
            TestUtils.assertWiremockServerRequestsEmptyThenShutdown(wireMockServer);
        } catch (UncheckedInterruptedException e) {
            LOGGER.error("Error while attempting to get the request done : ", e);
        }
    }
}
