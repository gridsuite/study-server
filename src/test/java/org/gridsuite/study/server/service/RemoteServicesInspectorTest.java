/**
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.api.WithAssertions;
import org.gridsuite.study.server.RemoteServicesProperties;
import org.gridsuite.study.server.StudyAppConfig;
import org.gridsuite.study.server.config.DisableCloudStream;
import org.gridsuite.study.server.config.DisableJpa;
import org.gridsuite.study.server.dto.AboutInfo;
import org.gridsuite.study.server.dto.AboutInfo.ModuleType;
import org.gridsuite.study.server.dto.ServiceStatusInfos;
import org.gridsuite.study.server.dto.ServiceStatusInfos.ServiceStatus;
import org.gridsuite.study.server.exception.PartialResultException;
import org.gridsuite.study.server.service.client.RemoteServiceName;
import org.gridsuite.study.server.utils.elasticsearch.DisableElasticsearch;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.info.InfoEndpoint;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import java.net.SocketException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestToUriTemplate;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@Slf4j
@DisableElasticsearch
@DisableCloudStream
@DisableJpa
@Import({StudyAppConfig.class, RemoteServicesProperties.class})
@RestClientTest({RemoteServicesInspector.class, StudyServerExecutionService.class})
@TestPropertySource(properties = {
    "gridsuite.services.loadflow-server.optional=true"
})
@ExtendWith({MockitoExtension.class})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.MethodName.class)
class RemoteServicesInspectorTest implements WithAssertions {
    @Autowired
    private RemoteServicesProperties remoteServicesProperties;

    @Autowired
    private RemoteServicesInspector remoteServicesInspector;

    @Autowired
    private ObjectMapper objectMapper;

    private static final JsonNode EMPTY_OBJ = JsonNodeFactory.instance.objectNode();

    @MockitoBean
    private InfoEndpoint infoEndpoint;

    private MockRestServiceServer server;

    @TestConfiguration
    public static class TestConfig {
        static MockRestServiceServer server;

        @Bean
        public RestClient.Builder testRestClientBuilder() {
            RestClient.Builder builder = Mockito.spy(RestClient.builder());
            server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
            Mockito.doReturn(builder).when(builder).requestFactory(Mockito.any(ClientHttpRequestFactory.class));
            return builder;
        }
    }

    @BeforeAll
    void setup() {
        server = TestConfig.server;
        assertThat(remoteServicesProperties.getServices().get(RemoteServiceName.LOADFLOW_SERVER.serviceName()).isOptional()).isTrue();
        remoteServicesProperties.setServices(Arrays.stream(RemoteServiceName.values())
            .filter(name -> name != RemoteServiceName.USER_IDENTITY_SERVER)
            .collect(Collectors.toMap(
                RemoteServiceName::serviceName,
                name -> new RemoteServicesProperties.Service("http://" + name.serviceName() + "/", false))));
    }

    @BeforeEach
    void prepareCleanEnv() {
        remoteServicesProperties.getRemoteServiceViewFilter().clear();
        setRemoteServiceViewDefault(EnumSet.allOf(RemoteServiceName.class));
        remoteServicesProperties.getServices().values().forEach(service -> service.setOptional(false));
    }

    @AfterEach
    void serverCheckup() {
        try {
            server.verify();
        } finally {
            server.reset();
        }
    }

    /**
     * Test timeout (with a little range) for testing methods doing request in parallel
     */
    @Timeout(value = RemoteServicesInspector.REQUEST_TIMEOUT_IN_MS + 500L, unit = TimeUnit.MILLISECONDS)
    @interface TimeoutRemotes { }

    @Test
    void testOptionalServicesUp() {
        testOptionalServices("{\"status\":\"UP\"}", ServiceStatus.UP, 0);
    }

    @Test
    void testOptionalServicesDown() {
        testOptionalServices("{\"status\":\"DOWN\"}", ServiceStatus.DOWN, 0);
    }

    @Test
    void testOptionalServicesMalformedJson() {
        testOptionalServices("{\"malformed json\":", ServiceStatus.DOWN, 0);
    }

    @Test
    void testOptionalServicesUnexpectedJson() {
        testOptionalServices("{\"unexpected_property\":\"UP\"}", ServiceStatus.DOWN, 0);
    }

    @TimeoutRemotes
    @Test
    void testOptionalServicesWithLatency() {
        testOptionalServices("{\"status\":\"DOWN\"}", ServiceStatus.DOWN, 2000);
    }

    @Test
    void testOptionalServiceUpSyncCaseInsensitive() {
        assertOptionalServiceUpSync("{\"status\":\"uP\"}", true);
    }

    @Test
    void testOptionalServiceDownSync() {
        assertOptionalServiceUpSync("{\"status\":\"DOWN\"}", false);
    }

    @Test
    void testOptionalServiceUpSyncWithMissingStatus() {
        assertOptionalServiceUpSync("{\"unexpected_property\":\"UP\"}", false);
    }

    @Test
    void testOptionalServiceUpSyncWithMalformedJson() {
        assertOptionalServiceUpSync("{\"malformed json\":", false);
    }

    @Test
    void testOptionalServiceUpSyncWithNetworkError() {
        final RemoteServicesProperties.Service service = new RemoteServicesProperties.Service("http://sync-service", false);
        server.expect(requestToUriTemplate("http://{service}/actuator/health", "sync-service"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(new SocketException("Test no server")));

        assertThat(remoteServicesInspector.isServiceUp("sync-service", service)).isFalse();
    }

    @Test
    void testOptionalServiceUpSyncWithNullService() {
        assertThatNullPointerException().isThrownBy(() -> remoteServicesInspector.isServiceUp("sync-service", null))
                .withMessage("service is marked non-null but is null");
    }

    private void assertOptionalServiceUpSync(final String jsonResponse, final boolean expected) {
        final RemoteServicesProperties.Service service = new RemoteServicesProperties.Service("http://sync-service", false);
        server.expect(requestToUriTemplate("http://{service}/actuator/health", "sync-service"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(jsonResponse, MediaType.APPLICATION_JSON));

        assertThat(remoteServicesInspector.isServiceUp("sync-service", service)).isEqualTo(expected);
    }

    @Test
    void testGetService() {
        final RemoteServiceName serviceName = RemoteServiceName.LOADFLOW_SERVER;

        assertThat(remoteServicesInspector.getService(serviceName))
                .isSameAs(remoteServicesProperties.getServices().get(serviceName.serviceName()));
    }

    @Test
    void testGetServiceNotFound() {
        assertThat(remoteServicesInspector.getService(RemoteServiceName.USER_IDENTITY_SERVER)).isNull();
    }

    private void testOptionalServices(final String jsonResponse, final ServiceStatus statusTest, int delayResponse) {
        // select 3 services to be optional
        final List<String> optionalServices = List.of(RemoteServiceName.LOADFLOW_SERVER.serviceName(), RemoteServiceName.SECURITY_ANALYSIS_SERVER.serviceName(),
                RemoteServiceName.VOLTAGE_INIT_SERVER.serviceName());
        optionalServices.forEach(name -> remoteServicesProperties.getServices().get(name).setOptional(true));

        // any optional service will be mocked with JSON to respond
        optionalServices.forEach(name -> server.expect(requestToUriTemplate("http://{service}/actuator/health", name))
                .andExpect(method(HttpMethod.GET)).andRespond(request -> {
                    try {
                        Thread.sleep(delayResponse);
                    } catch (InterruptedException ex) {
                        log.error("wait before request interrupted", ex);
                    }
                    return withSuccess(jsonResponse, MediaType.APPLICATION_JSON).createResponse(request);
                }));

        // all services are supposed to be Up/Down
        assertThat(remoteServicesInspector.getOptionalServices()).containsExactlyInAnyOrder(
                new ServiceStatusInfos(RemoteServiceName.LOADFLOW_SERVER, statusTest),
                new ServiceStatusInfos(RemoteServiceName.SECURITY_ANALYSIS_SERVER, statusTest),
                new ServiceStatusInfos(RemoteServiceName.VOLTAGE_INIT_SERVER, statusTest)
        );
    }

    @Test
    void testServiceInfoGetData() throws Exception {
        testServiceInfo(0, (RemoteServiceName) null);
        assertThat(remoteServicesInspector.getServicesInfo(null)).containsExactlyInAnyOrderEntriesOf(Arrays.stream(RemoteServiceName.values())
                .collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ)));
    }

    @TimeoutRemotes
    @Test
    void testServiceInfoRequestsParallelized() throws Exception {
        testServiceInfo((int) RemoteServicesInspector.REQUEST_TIMEOUT_IN_MS, (RemoteServiceName) null);
        assertThat(remoteServicesInspector.getServicesInfo(null)).containsExactlyInAnyOrderEntriesOf(Arrays.stream(RemoteServiceName.values())
                .collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ)));
    }

    @Test
    void testServiceInfoReturnPartialResultIfNotUnavailable() {
        testServiceInfo(0, RemoteServiceName.LOADFLOW_SERVER);
        serverExpectInfo(RemoteServiceName.LOADFLOW_SERVER).andRespond(withException(new SocketException("Test no server")));
        final Map<String, JsonNode> expected = Arrays.stream(RemoteServiceName.values())
                .collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ));
        expected.put(RemoteServiceName.LOADFLOW_SERVER.serviceName(), NullNode.instance);
        assertThatThrownBy(() -> remoteServicesInspector.getServicesInfo(null))
            .asInstanceOf(InstanceOfAssertFactories.throwable(PartialResultException.class))
            .extracting(PartialResultException::getResult, InstanceOfAssertFactories.map(String.class, JsonNode.class)).as("result")
            .containsExactlyInAnyOrderEntriesOf(expected);
    }

    @Test
    void testServiceInfoExistingFilter() throws Exception {
        final EnumSet<RemoteServiceName> studyView = EnumSet.of(
            RemoteServiceName.STUDY_SERVER,
            RemoteServiceName.STUDY_NOTIFICATION_SERVER,
            RemoteServiceName.CONFIG_SERVER,
            RemoteServiceName.CONFIG_NOTIFICATION_SERVER
        );
        remoteServicesProperties.getRemoteServiceViewFilter().put(
            FrontService.STUDY,
            studyView.stream().map(RemoteServiceName::serviceName).toList());
        testServiceInfo(0, EnumSet.of(
                // STUDY_SERVER is done locally
                RemoteServiceName.STUDY_NOTIFICATION_SERVER,
                RemoteServiceName.CONFIG_SERVER,
                RemoteServiceName.CONFIG_NOTIFICATION_SERVER
        ));
        assertThat(remoteServicesInspector.getServicesInfo(FrontService.STUDY)).containsExactlyInAnyOrderEntriesOf(
            studyView.stream().collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ))
        );
    }

    @Test
    void testServiceInfoNonExistingFilter() throws Exception {
        testServiceInfo(0, (RemoteServiceName) null);
        assertThat(remoteServicesInspector.getServicesInfo(FrontService.STUDY)).containsExactlyInAnyOrderEntriesOf(
            Arrays.stream(RemoteServiceName.values())
                  .collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ)));
    }

    @Test
    void testServiceInfoDefaultFilter() throws Exception {
        final EnumSet<RemoteServiceName> services = EnumSet.of(
                RemoteServiceName.SECURITY_ANALYSIS_SERVER,
                RemoteServiceName.SENSITIVITY_ANALYSIS_SERVER,
                RemoteServiceName.SHORTCIRCUIT_SERVER,
                RemoteServiceName.VOLTAGE_INIT_SERVER
        );
        setRemoteServiceViewDefault(services);
        testServiceInfo(0, services);
        assertThat(remoteServicesInspector.getServicesInfo(null)).containsExactlyInAnyOrderEntriesOf(
            services.stream().collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ)));
    }

    @Test
    void testServiceInfoDefaultIfNonExistingFilter() throws Exception {
        final EnumSet<RemoteServiceName> services = EnumSet.of(
                RemoteServiceName.CONFIG_SERVER,
                RemoteServiceName.EXPLORE_SERVER,
                RemoteServiceName.VOLTAGE_INIT_SERVER
        );
        setRemoteServiceViewDefault(services);
        testServiceInfo(0, services);
        assertThat(remoteServicesInspector.getServicesInfo(FrontService.STUDY)).containsExactlyInAnyOrderEntriesOf(
            services.stream().collect(Collectors.toMap(RemoteServiceName::serviceName, srv -> EMPTY_OBJ)));
    }

    private void testServiceInfo(final int delay, final RemoteServiceName skipSrv) {
        testServiceInfo(delay, EnumSet.complementOf(EnumSet.of(RemoteServiceName.STUDY_SERVER,
                skipSrv == null ? RemoteServiceName.STUDY_SERVER : skipSrv)));
    }

    private void testServiceInfo(final int delay, final EnumSet<RemoteServiceName> mockSrv) {
        Mockito.when(infoEndpoint.info()).thenReturn(Collections.emptyMap());
        for (final RemoteServiceName service : mockSrv) {
            serverExpectInfo(service).andRespond(request -> {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ex) {
                    log.error("wait before request interrupted", ex);
                }
                return withSuccess("{}", MediaType.APPLICATION_JSON).createResponse(request);
            });
        }
    }

    private ResponseActions serverExpectInfo(@NonNull final RemoteServiceName service) {
        return server.expect(requestToUriTemplate("http://{service}/actuator/info", service.serviceName()))
                .andExpect(method(HttpMethod.GET));
    }

    private void setRemoteServiceViewDefault(EnumSet<RemoteServiceName> serviceNames) {
        remoteServicesProperties.getRemoteServiceViewDefault().clear();
        remoteServicesProperties.getRemoteServiceViewDefault().addAll(
            serviceNames.stream().map(RemoteServiceName::serviceName).toList());
    }

    @Test
    void testServiceAboutInfosNotNull() {
        assertThatNullPointerException().isThrownBy(() -> remoteServicesInspector.convertServicesInfoToAboutInfo(null))
                .withMessage("infos is marked non-null but is null");
    }

    @Test
    void testServiceAboutInfosWithEmpty() {
        assertThat(remoteServicesInspector.convertServicesInfoToAboutInfo(Map.of())).isEmpty();
    }

    @Test
    void testServiceAboutInfosWithNullJson() {
        assertThat(remoteServicesInspector.convertServicesInfoToAboutInfo(Map.of("test", NullNode.instance))).containsExactly(
                new AboutInfo(ModuleType.SERVER, "test", null, null)
        );
    }

    @Test
    void testServiceAboutInfosConvert() throws Exception {
        final Map<String, JsonNode> rawInfos = objectMapper.readValue(this.getClass().getClassLoader().getResource("servers_infos_short.json"), new TypeReference<>() { });
        assertThat(remoteServicesInspector.convertServicesInfoToAboutInfo(rawInfos)).containsExactlyInAnyOrder(
                new AboutInfo(ModuleType.SERVER, "Study Server", "1.0.0-SNAPSHOT", "v1.0.0-1"),
                new AboutInfo(ModuleType.SERVER, "Explore server", "1.0.0-SNAPSHOT", "v0.18.0"),
                new AboutInfo(ModuleType.SERVER, "Multiple tags", "1.0.0-SNAPSHOT", "v3")
        );
    }
}
