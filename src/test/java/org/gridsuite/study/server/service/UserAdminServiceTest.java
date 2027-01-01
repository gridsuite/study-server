/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.ContextConfigurationWithTestChannel;
import org.gridsuite.study.server.dto.ComputationType;
import org.gridsuite.study.server.dto.QuotaState;
import org.gridsuite.study.server.dto.QuotaType;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.QuotaConsumptionRepository;
import org.gridsuite.study.server.service.loadflow.LoadFlowRestService;
import org.gridsuite.study.server.service.pccmin.PccMinRestService;
import org.gridsuite.study.server.service.securityanalysis.SecurityAnalysisRestService;
import org.gridsuite.study.server.service.sensitivityanalysis.SensitivityAnalysisRestService;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitRestService;
import org.gridsuite.study.server.service.stateestimation.StateEstimationRestService;
import org.gridsuite.study.server.service.voltageinit.VoltageInitRestService;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @author Ghiles Abdellah {@literal <ghiles.abdellah at rte-france.com>}
 *
 * Unit tests for {@link UserAdminService}, focusing on the atomic quota check-and-consume REST call and the
 * local mapping between a computation's result UUID and the quotaId consumed for it, introduced alongside
 * {@link QuotaType}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisableElasticsearch
@ContextConfigurationWithTestChannel
class UserAdminServiceTest {
    private static final String USER_ID = "userId";
    private static final UUID STUDY_UUID = UUID.randomUUID();
    private static final UUID NODE_UUID = UUID.randomUUID();
    private static final UUID ROOT_NETWORK_UUID = UUID.randomUUID();

    @Autowired
    private UserAdminService userAdminService;

    @Autowired
    private QuotaConsumptionRepository quotaConsumptionRepository;

    @MockitoBean(answers = RETURNS_DEEP_STUBS)
    private RestClient restClient;

    private ShortCircuitRestService shortCircuitRestService;
    private NotificationService notificationService;
    private RootNetworkNodeInfoService rootNetworkNodeInfoService;

    @BeforeEach
    void setUp() {
        // header() returns a generic self type that deep stubs cannot follow: make it return the same spec
        RestClient.RequestHeadersSpec<?> getSpec = restClient.get().uri(anyString());
        doReturn(getSpec).when(getSpec).header(anyString(), any(String[].class));
        RestClient.RequestBodySpec postSpec = restClient.post().uri(anyString());
        doReturn(postSpec).when(postSpec).header(anyString(), any(String[].class));
        Mockito.clearInvocations(restClient, getSpec, postSpec);
        // only the stop dependencies are needed, the real userAdminService keeps the quota mapping semantics
        shortCircuitRestService = mock(ShortCircuitRestService.class);
        notificationService = mock(NotificationService.class);
        rootNetworkNodeInfoService = spy(new RootNetworkNodeInfoService(null, null, null,
                mock(LoadFlowRestService.class), mock(SecurityAnalysisRestService.class), mock(SensitivityAnalysisRestService.class),
                shortCircuitRestService, mock(VoltageInitRestService.class), null, null, null,
                mock(StateEstimationRestService.class), mock(PccMinRestService.class), null, null, null,
                userAdminService, notificationService));
    }

    @AfterEach
    void cleanDB() {
        quotaConsumptionRepository.deleteAll();
    }

    @Test
    void testGetUserQuotaState() {
        Map<QuotaType, QuotaState> expectedState = Map.of(
                QuotaType.LOAD_FLOW, new QuotaState(1, 5),
                QuotaType.BUILD, new QuotaState(0, 10));
        when(restClient.get().uri(anyString()).retrieve().body(
                Mockito.<ParameterizedTypeReference<Map<QuotaType, QuotaState>>>any()))
                .thenReturn(expectedState);
        Mockito.clearInvocations(restClient.get());

        Map<QuotaType, QuotaState> result = userAdminService.getUserQuotaState(USER_ID);

        assertEquals(expectedState, result);
        verify(restClient.get(), times(1)).uri(matches(".*/users/" + USER_ID + "/quota/state$"));
        verify(restClient.get().uri(anyString()), times(1)).header("userId", USER_ID);
    }

    @Test
    void testConsumeQuotaReturnsQuotaId() {
        UUID quotaId = UUID.randomUUID();
        when(restClient.post().uri(anyString()).retrieve().body(UUID.class)).thenReturn(quotaId);
        Mockito.clearInvocations(restClient.post());

        UUID result = userAdminService.consumeQuota(USER_ID, QuotaType.SHORT_CIRCUIT);

        assertEquals(quotaId, result);
        verify(restClient.post(), times(1)).uri(matches(".*/users/" + USER_ID + "/quota/SHORT_CIRCUIT/consume$"));
        verify(restClient.post().uri(anyString()), times(1)).header("userId", USER_ID);
    }

    @Test
    void testConsumeQuotaThrowsStudyExceptionWhenQuotaExhausted() {
        when(restClient.post().uri(anyString()).retrieve().body(UUID.class))
                .thenThrow(HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "Bad Request", null, null, null));

        assertThrows(StudyException.class, () -> userAdminService.consumeQuota(USER_ID, QuotaType.SHORT_CIRCUIT));
    }

    @Test
    void testReleaseQuotaIdCallsReleaseEndpoint() {
        UUID quotaId = UUID.randomUUID();

        userAdminService.releaseQuotaId(USER_ID, quotaId);

        verify(restClient.post(), times(1)).uri(matches(".*/users/" + USER_ID + "/quota/" + quotaId + "/release$"));
        verify(restClient.post().uri(anyString()), times(1)).header("userId", USER_ID);
    }

    @Test
    void testReleaseQuotaIdWithoutUserDoesNotCallUserAdmin() {
        Mockito.clearInvocations(restClient);

        userAdminService.releaseQuotaId(null, UUID.randomUUID());

        verify(restClient, never()).post();
    }

    @Test
    void testRegisterThenReleaseQuotaUsesLocalMapping() {
        UUID resultUuid = UUID.randomUUID();
        UUID quotaId = UUID.randomUUID();

        userAdminService.registerQuotaConsumption(resultUuid, quotaId);
        assertTrue(quotaConsumptionRepository.findById(resultUuid).isPresent());

        assertTrue(userAdminService.releaseQuota(USER_ID, resultUuid));

        verify(restClient.post(), times(1)).uri(matches(".*/users/" + USER_ID + "/quota/" + quotaId + "/release$"));
        assertTrue(quotaConsumptionRepository.findById(resultUuid).isEmpty());
    }

    @Test
    void testReleaseQuotaIsNoOpWhenNoMappingRegistered() {
        assertFalse(userAdminService.releaseQuota(USER_ID, UUID.randomUUID()));

        verify(restClient, times(0)).post();
    }

    @Test
    void testReleaseQuotaWithNullResultUuid() {
        assertTrue(userAdminService.releaseQuota(USER_ID, null));

        verify(restClient, times(0)).post();
    }

    @Test
    void testRegisterThenReleaseFailedQuotaIdUsesLocalMapping() {
        UUID resultUuid = UUID.randomUUID();
        UUID quotaId = UUID.randomUUID();

        userAdminService.registerQuotaConsumption(resultUuid, quotaId);
        assertTrue(quotaConsumptionRepository.findByQuotaId(quotaId).isPresent());

        userAdminService.releaseFailedQuotaId(USER_ID, quotaId);

        verify(restClient.post(), times(1)).uri(matches(".*/users/" + USER_ID + "/quota/" + quotaId + "/release$"));
        assertTrue(quotaConsumptionRepository.findByQuotaId(quotaId).isEmpty());
    }

    @Test
    void testReleaseFailedQuotaIdCallsReleaseEndpointWhenNoMappingRegistered() {
        UUID quotaId = UUID.randomUUID();

        userAdminService.releaseFailedQuotaId(USER_ID, quotaId);

        verify(restClient.post(), times(1)).uri(matches(".*/users/" + USER_ID + "/quota/" + quotaId + "/release$"));
    }

    private static Stream<Arguments> stopComputations() {
        return Stream.of(
                Arguments.of(ComputationType.LOAD_FLOW, QuotaType.LOAD_FLOW, (Consumer<RootNetworkNodeInfoService>) s -> s.stopLoadFlow(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID)),
                Arguments.of(ComputationType.SECURITY_ANALYSIS, QuotaType.SECURITY_ANALYSIS, (Consumer<RootNetworkNodeInfoService>) s -> s.stopSecurityAnalysis(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID)),
                Arguments.of(ComputationType.SENSITIVITY_ANALYSIS, QuotaType.SENSITIVITY_ANALYSIS, (Consumer<RootNetworkNodeInfoService>) s -> s.stopSensitivityAnalysis(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID)),
                Arguments.of(ComputationType.SHORT_CIRCUIT, QuotaType.SHORT_CIRCUIT, (Consumer<RootNetworkNodeInfoService>) s -> s.stopShortCircuitAnalysis(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID)),
                Arguments.of(ComputationType.VOLTAGE_INITIALIZATION, QuotaType.VOLTAGE_INITIALIZATION, (Consumer<RootNetworkNodeInfoService>) s -> s.stopVoltageInit(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID)),
                Arguments.of(ComputationType.STATE_ESTIMATION, QuotaType.STATE_ESTIMATION, (Consumer<RootNetworkNodeInfoService>) s -> s.stopStateEstimation(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID)),
                Arguments.of(ComputationType.PCC_MIN, QuotaType.PCC_MIN, (Consumer<RootNetworkNodeInfoService>) s -> s.stopPccMin(STUDY_UUID, NODE_UUID,
                        ROOT_NETWORK_UUID, USER_ID))
        );
    }

    @ParameterizedTest
    @MethodSource("stopComputations")
    void testStopReleasesAndNotifiesQuota(ComputationType computationType, QuotaType quotaType, Consumer<RootNetworkNodeInfoService> stop) {
        UUID resultUuid = UUID.randomUUID();
        userAdminService.registerQuotaConsumption(resultUuid, UUID.randomUUID());
        doReturn(resultUuid).when(rootNetworkNodeInfoService).getComputationResultUuid(NODE_UUID, ROOT_NETWORK_UUID, computationType);

        stop.accept(rootNetworkNodeInfoService);

        assertTrue(quotaConsumptionRepository.findById(resultUuid).isEmpty());
        verify(notificationService, times(1)).emitQuotaChange(USER_ID, quotaType);
    }

    @Test
    void testStopFailureStillReleasesAndNotifiesQuota() {
        UUID resultUuid = UUID.randomUUID();
        userAdminService.registerQuotaConsumption(resultUuid, UUID.randomUUID());
        doReturn(resultUuid).when(rootNetworkNodeInfoService).getComputationResultUuid(NODE_UUID, ROOT_NETWORK_UUID, ComputationType.SHORT_CIRCUIT);
        doThrow(new RuntimeException("stop failed")).when(shortCircuitRestService).stopShortCircuitAnalysis(STUDY_UUID, NODE_UUID, ROOT_NETWORK_UUID, resultUuid, USER_ID);

        assertThrows(RuntimeException.class, () -> rootNetworkNodeInfoService.stopShortCircuitAnalysis(STUDY_UUID, NODE_UUID, ROOT_NETWORK_UUID, USER_ID));

        assertTrue(quotaConsumptionRepository.findById(resultUuid).isEmpty());
        verify(notificationService, times(1)).emitQuotaChange(USER_ID, QuotaType.SHORT_CIRCUIT);
    }

    @Test
    void testStopAfterQuotaAlreadyReleasedDoesNotNotify() {
        // the result was consumed before the stop: no mapping left
        doReturn(UUID.randomUUID()).when(rootNetworkNodeInfoService).getComputationResultUuid(NODE_UUID, ROOT_NETWORK_UUID, ComputationType.SHORT_CIRCUIT);

        rootNetworkNodeInfoService.stopShortCircuitAnalysis(STUDY_UUID, NODE_UUID, ROOT_NETWORK_UUID, USER_ID);

        verify(restClient, times(0)).post();
        verify(notificationService, never()).emitQuotaChange(any(), any());
    }

    @Test
    void testStopWithoutResultDoesNotNotify() {
        doReturn(null).when(rootNetworkNodeInfoService).getComputationResultUuid(NODE_UUID, ROOT_NETWORK_UUID, ComputationType.SHORT_CIRCUIT);

        rootNetworkNodeInfoService.stopShortCircuitAnalysis(STUDY_UUID, NODE_UUID, ROOT_NETWORK_UUID, USER_ID);

        verify(restClient, times(0)).post();
        verify(notificationService, never()).emitQuotaChange(any(), any());
    }
}
