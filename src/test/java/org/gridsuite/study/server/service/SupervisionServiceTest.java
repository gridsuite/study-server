/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.junit5.StartStop;
import org.gridsuite.study.server.ContextConfigurationWithTestChannel;
import org.gridsuite.study.server.dto.CreatedStudyBasicInfos;
import org.gridsuite.study.server.dto.elasticsearch.EquipmentInfos;
import org.gridsuite.study.server.dto.elasticsearch.TombstonedEquipmentInfos;
import org.gridsuite.study.server.service.asymmetricalload.AsymmetricalLoadRestService;
import org.gridsuite.study.server.service.dynamicmargincalculation.DynamicMarginCalculationRestService;
import org.gridsuite.study.server.service.dynamicsecurityanalysis.DynamicSecurityAnalysisRestService;
import org.gridsuite.study.server.service.dynamicsimulation.DynamicSimulationRestService;
import org.gridsuite.study.server.service.logicalcontrols.LogicalControlsRestService;
import org.gridsuite.study.server.service.pccmin.PccMinRestService;
import org.gridsuite.study.server.service.securityanalysis.SecurityAnalysisRestService;
import org.gridsuite.study.server.service.sensitivityanalysis.SensitivityAnalysisRestService;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitRestService;
import org.gridsuite.study.server.service.stateestimation.StateEstimationRestService;
import org.gridsuite.study.server.service.supervision.SupervisionIndexationService;
import org.gridsuite.study.server.service.voltageinit.VoltageInitRestService;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

import static org.gridsuite.study.server.StudyConstants.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * @author Antoine Bouhours <antoine.bouhours at rte-france.com>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ContextConfigurationWithTestChannel
@DisableElasticsearch
class SupervisionServiceTest {

    @MockitoBean
    ElasticsearchOperations elasticsearchOperations;

    @MockitoBean
    IndexOperations indexOperations;

    @Autowired
    SupervisionIndexationService supervisionIndexationService;

    @Autowired
    private DynamicSimulationRestService dynamicSimulationRestService;

    @Autowired
    private DynamicSecurityAnalysisRestService dynamicSecurityAnalysisRestService;

    @Autowired
    private DynamicMarginCalculationRestService dynamicMarginCalculationRestService;

    @Autowired
    private SecurityAnalysisRestService securityAnalysisRestService;

    @Autowired
    private SensitivityAnalysisRestService sensitivityAnalysisRestService;

    @Autowired
    private ShortCircuitRestService shortCircuitRestService;

    @Autowired
    private VoltageInitRestService voltageInitRestService;

    @Autowired
    private StateEstimationRestService stateEstimationRestService;

    @Autowired
    private PccMinRestService pccMinRestService;

    @Autowired
    private AsymmetricalLoadRestService asymmetricalLoadRestService;

    @Autowired
    private LogicalControlsRestService logicalControlsRestService;

    @StartStop
    final MockWebServer server = new MockWebServer();

    private record DeleteRequest(String path, String userId, Runnable deleteAllResults) {
    }

    private void setComputationClientsBaseUri(String baseUri) {
        dynamicSimulationRestService.setBaseUri(baseUri);
        dynamicSecurityAnalysisRestService.setBaseUri(baseUri);
        dynamicMarginCalculationRestService.setBaseUri(baseUri);
        securityAnalysisRestService.setBaseUri(baseUri);
        sensitivityAnalysisRestService.setBaseUri(baseUri);
        shortCircuitRestService.setBaseUri(baseUri);
        voltageInitRestService.setBaseUri(baseUri);
        stateEstimationRestService.setBaseUri(baseUri);
        pccMinRestService.setBaseUri(baseUri);
        asymmetricalLoadRestService.setBaseUri(baseUri);
        logicalControlsRestService.setBaseUri(baseUri);
    }

    @Test
    void computationRestClientsDeleteAllResultsWithCorrectPathsAndHeaders() throws Exception {
        String baseUrl = server.url("").toString();
        baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        setComputationClientsBaseUri(baseUrl);

        List<DeleteRequest> deleteRequests = List.of(
            new DeleteRequest(DELIMITER + DYNAMIC_SIMULATION_API_VERSION + "/supervision/results", null, dynamicSimulationRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + DYNAMIC_SECURITY_ANALYSIS_API_VERSION + "/supervision/results", null, dynamicSecurityAnalysisRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + DYNAMIC_MARGIN_CALCULATION_API_VERSION + "/supervision/results", null, dynamicMarginCalculationRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/supervision/results", null, securityAnalysisRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + SENSITIVITY_ANALYSIS_API_VERSION + "/supervision/results", null, sensitivityAnalysisRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + SHORT_CIRCUIT_API_VERSION + "/supervision/results", null, shortCircuitRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + VOLTAGE_INIT_API_VERSION + "/supervision/results", "supervision-user", () -> voltageInitRestService.deleteAllResults("supervision-user")),
            new DeleteRequest(DELIMITER + STATE_ESTIMATION_API_VERSION + "/supervision/results", null, stateEstimationRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + PCC_MIN_API_VERSION + "/supervision/results", null, pccMinRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + PCC_MIN_API_VERSION + "/supervision/asymmetrical-load/results", null, asymmetricalLoadRestService::deleteAllResults),
            new DeleteRequest(DELIMITER + STATE_ESTIMATION_API_VERSION + "/supervision/logical-controls/results", null, logicalControlsRestService::deleteAllResults)
        );

        for (DeleteRequest deleteRequest : deleteRequests) {
            server.enqueue(new MockResponse.Builder().code(200).build());
            deleteRequest.deleteAllResults().run();
            RecordedRequest request = server.takeRequest();
            assertEquals("DELETE", request.getMethod());
            assertEquals(deleteRequest.path(), request.getUrl().encodedPath());
            assertEquals(deleteRequest.userId(), request.getHeaders().get(HEADER_USER_ID));
        }
    }

    @Test
    void computationRestClientPropagatesRemoteErrors() {
        String baseUrl = server.url("").toString();
        baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        dynamicSimulationRestService.setBaseUri(baseUrl);
        server.enqueue(new MockResponse.Builder().code(503).build());

        assertThrows(RestClientResponseException.class, dynamicSimulationRestService::deleteAllResults);
    }

    @Test
    void recreateStudyIndicesThrowsExceptionWhenDeleteFails() {
        when(elasticsearchOperations.indexOps(CreatedStudyBasicInfos.class)).thenReturn(indexOperations);
        when(elasticsearchOperations.indexOps(EquipmentInfos.class)).thenReturn(indexOperations);
        when(elasticsearchOperations.indexOps(TombstonedEquipmentInfos.class)).thenReturn(indexOperations);
        when(indexOperations.delete()).thenReturn(false);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> supervisionIndexationService.recreateStudyIndices());

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getStatusCode());
        String reason = Objects.requireNonNull(exception.getReason());
        assertTrue(reason.contains("Failed to delete ElasticSearch index for"));
        verify(elasticsearchOperations, times(1)).indexOps(any(Class.class));
        verify(indexOperations, times(1)).delete();
        verify(indexOperations, never()).createWithMapping();
    }

    @Test
    void recreateStudyIndicesThrowsExceptionWhenCreateFails() {
        when(elasticsearchOperations.indexOps(CreatedStudyBasicInfos.class)).thenReturn(indexOperations);
        when(elasticsearchOperations.indexOps(EquipmentInfos.class)).thenReturn(indexOperations);
        when(elasticsearchOperations.indexOps(TombstonedEquipmentInfos.class)).thenReturn(indexOperations);
        when(indexOperations.delete()).thenReturn(true);
        when(indexOperations.createWithMapping()).thenReturn(false);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> supervisionIndexationService.recreateStudyIndices());

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getStatusCode());
        String reason = Objects.requireNonNull(exception.getReason());
        assertTrue(reason.contains("Failed to create ElasticSearch index for"));
        verify(elasticsearchOperations, times(1)).indexOps(any(Class.class));
        verify(indexOperations, times(1)).delete();
        verify(indexOperations, times(1)).createWithMapping();
    }

    @Test
    void recreateStudyIndicesSuccess() {
        when(elasticsearchOperations.indexOps(CreatedStudyBasicInfos.class)).thenReturn(indexOperations);
        when(elasticsearchOperations.indexOps(EquipmentInfos.class)).thenReturn(indexOperations);
        when(elasticsearchOperations.indexOps(TombstonedEquipmentInfos.class)).thenReturn(indexOperations);
        when(indexOperations.delete()).thenReturn(true);
        when(indexOperations.createWithMapping()).thenReturn(true);

        supervisionIndexationService.recreateStudyIndices();

        verify(elasticsearchOperations, times(3)).indexOps(any(Class.class));
        verify(indexOperations, times(3)).delete();
        verify(indexOperations, times(3)).createWithMapping();
    }

    @AfterEach
    void verifyNoMoreInteractionsMocks() {
        verifyNoMoreInteractions(elasticsearchOperations);
        verifyNoMoreInteractions(indexOperations);
    }
}
