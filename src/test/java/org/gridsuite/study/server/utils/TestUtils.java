/**
 * Copyright (c) 2022, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.utils;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.google.common.io.ByteStreams;
import com.powsybl.commons.exceptions.UncheckedInterruptedException;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okio.Buffer;
import org.assertj.core.api.ThrowableAssert;
import org.assertj.core.api.ThrowableAssertAlternative;
import org.gridsuite.study.server.dto.Report;
import org.gridsuite.study.server.error.StudyBusinessErrorCode;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.networkmodificationtree.dto.NetworkModificationNode;
import org.gridsuite.study.server.nodeactivity.AbstractNodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkRepository;
import org.gridsuite.study.server.repository.voltageinit.StudyVoltageInitParametersEntity;
import org.gridsuite.study.server.service.StudyServerExecutionService;
import org.gridsuite.study.server.utils.assertions.Assertions;
import org.gridsuite.study.server.utils.wiremock.UserAdminServerStubs;
import org.gridsuite.study.server.utils.wiremock.WireMockStubs;
import org.junit.platform.commons.util.StringUtils;
import org.mockito.stubbing.Answer;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.gridsuite.study.server.notification.NotificationService.UPDATE_TYPE_ALL_COMPUTATION_STATUS;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */
@Service
public final class TestUtils {

    //output destinations
    public static final String STUDY_UPDATE_DESTINATION = "study.update";
    public static final String ELEMENT_UPDATE_DESTINATION = "element.update";

    private static final long TIMEOUT = 100;
    private static final long MESSAGE_TIMEOUT = 1000;
    public static final String USER_DEFAULT_PROFILE_JSON = """
        {
            "id":null,
            "name":"default profile",
            "loadFlowParameterId":null,
            "securityAnalysisParameterId":null,
            "sensitivityAnalysisParameterId":null,
            "shortcircuitParameterId":null,
            "voltageInitParameterId":null,
            "allLinksValid":null,
            "maxAllowedCases":20,
            "maxAllowedBuilds":20,
            "spreadsheetConfigCollectionId":null,
            "networkVisualizationParameterId":null,
            "workspaceId":null
        }""";

    private final RootNetworkRepository rootNetworkRepository;

    public TestUtils(RootNetworkRepository rootNetworkRepository) {
        this.rootNetworkRepository = rootNetworkRepository;
    }

    public UUID getOneRootNetworkUuid(UUID studyUuid) {
        return getOneRootNetwork(studyUuid).getId();
    }

    public RootNetworkEntity getOneRootNetwork(UUID studyUuid) {
        return rootNetworkRepository.findAllWithInfosByStudyId(studyUuid).get(0);
    }

    public UUID getNetworkUuid(UUID studyUuid) {
        return getOneRootNetwork(studyUuid).getNetworkUuid();
    }

    public static Set<RequestWithBody> getRequestsWithBodyDone(int n, MockWebServer server) {
        return IntStream.range(0, n).mapToObj(i -> {
            try {
                var request = server.takeRequest(TIMEOUT, TimeUnit.MILLISECONDS);
                if (request == null) {
                    throw new AssertionError("Expected " + n + " requests, got only " + i);
                }
                return new RequestWithBody(request.getTarget(), request.getBody().utf8());
            } catch (InterruptedException e) {
                throw new UncheckedInterruptedException(e);
            }
        }).collect(Collectors.toSet());
    }

    public static void assertRequestMatches(String method, String path, MockWebServer server) {
        RecordedRequest recordedRequest;
        try {
            do {
                recordedRequest = Objects.requireNonNull(server.takeRequest(TIMEOUT, TimeUnit.MILLISECONDS));
                // skip quota start/end requests that are auto-handled and not part of test assertions
            } while (recordedRequest.getTarget() != null && recordedRequest.getTarget().matches("/v1/users/.*/quota/.*"));
        } catch (InterruptedException e) {
            throw new UncheckedInterruptedException(e);
        }
        assertEquals(method, recordedRequest.getMethod());
        assertNotNull(recordedRequest.getTarget());
        assertTrue(recordedRequest.getTarget().matches(path));
    }

    public static Set<String> getRequestsDone(int n, MockWebServer server) {
        return IntStream.range(0, n).mapToObj(i -> {
            try {
                RecordedRequest req;
                do {
                    req = Objects.requireNonNull(server.takeRequest(TIMEOUT, TimeUnit.MILLISECONDS));
                    // skip quota start/end requests that are auto-handled and not part of test assertions
                } while (req.getTarget() != null && req.getTarget().matches("/v1/users/.*/quota/.*"));
                return req.getTarget();
            } catch (InterruptedException e) {
                throw new UncheckedInterruptedException(e);
            }
        }).collect(Collectors.toSet());
    }

    //TODO: WHY is casename now mandatory ? there was @NotNull before as well
    public static StudyEntity createDummyStudy(UUID networkUuid, String networkId, UUID caseUuid, String caseFormat, String caseName, UUID importReportUuid,
                                               UUID loadFlowParametersUuid,
                                               UUID shortCircuitParametersUuid,
                                               UUID voltageInitParametersUuid,
                                               UUID securityAnalysisParametersUuid,
                                               UUID sensitivityParametersUuid,
                                               boolean applyModifications) {
        StudyEntity studyEntity = StudyEntity.builder().id(UUID.randomUUID())
            .loadFlowParametersUuid(loadFlowParametersUuid)
            .shortCircuitParametersUuid(shortCircuitParametersUuid)
            .voltageInitParametersUuid(voltageInitParametersUuid)
            .securityAnalysisParametersUuid(securityAnalysisParametersUuid)
            .sensitivityAnalysisParametersUuid(sensitivityParametersUuid)
            .voltageInitParameters(new StudyVoltageInitParametersEntity(applyModifications))
            .build();
        RootNetworkEntity rootNetworkEntity = RootNetworkEntity.builder().id(UUID.randomUUID()).name("rootNetworkName").tag("dum").caseFormat(caseFormat).caseUuid(caseUuid).caseName(caseName).networkId(networkId).networkUuid(networkUuid).reportUuid(importReportUuid).build();
        studyEntity.addRootNetwork(rootNetworkEntity);

        return studyEntity;
    }

    public static StudyEntity createDummyStudy(UUID networkUuid, String networkId, UUID caseUuid, String caseFormat, String caseName, UUID reportUuid, UUID networkVisuParametersUuid) {
        StudyEntity studyEntity = StudyEntity.builder().id(UUID.randomUUID())
                .networkVisualizationParametersUuid(networkVisuParametersUuid)
                .build();
        RootNetworkEntity rootNetworkEntity = RootNetworkEntity.builder().id(UUID.randomUUID()).name("rootNetworkName").tag("dum").caseFormat(caseFormat).caseUuid(caseUuid).caseName(caseName).networkId(networkId).networkUuid(networkUuid).reportUuid(reportUuid).build();
        studyEntity.addRootNetwork(rootNetworkEntity);
        return studyEntity;
    }

    public static StudyEntity createDummyStudy(UUID networkUuid, String networkId, UUID caseUuid, String caseFormat, String caseName, UUID spreadsheetCollectionUuid) {
        StudyEntity studyEntity = StudyEntity.builder().id(UUID.randomUUID())
                .spreadsheetConfigCollectionUuid(spreadsheetCollectionUuid)
                .build();
        RootNetworkEntity rootNetworkEntity = RootNetworkEntity.builder().id(UUID.randomUUID()).name("rootNetworkName").tag("dum").caseFormat(caseFormat).caseUuid(caseUuid).caseName(caseName).networkId(networkId).networkUuid(networkUuid).build();
        studyEntity.addRootNetwork(rootNetworkEntity);
        return studyEntity;
    }

    // TODO remove all createDummyStudy and use the builder
    public static class CreateDummyStudyBuilder {
        private UUID networkUuid;
        private String networkId;
        private UUID caseUuid;
        private String caseFormat;
        private String caseName;
        private UUID reportUuid;
        private UUID loadFlowParametersUuid;
        private UUID shortCircuitParametersUuid;
        private UUID securityAnalysisParametersUuid;
        private UUID sensitivityParametersUuid;
        private UUID stateEstimationParametersUuid;
        private UUID pccMinParametersUuid;
        private UUID asymmetricalLoadParametersUuid;

        public static CreateDummyStudyBuilder builder() {
            return new CreateDummyStudyBuilder();
        }

        public CreateDummyStudyBuilder setNetworkUuid(UUID networkUuid) {
            this.networkUuid = networkUuid;
            return this;
        }

        public CreateDummyStudyBuilder setNetworkId(String networkId) {
            this.networkId = networkId;
            return this;
        }

        public CreateDummyStudyBuilder setCaseUuid(UUID caseUuid) {
            this.caseUuid = caseUuid;
            return this;
        }

        public CreateDummyStudyBuilder setCaseFormat(String caseFormat) {
            this.caseFormat = caseFormat;
            return this;
        }

        public CreateDummyStudyBuilder setCaseName(String caseName) {
            this.caseName = caseName;
            return this;
        }

        public CreateDummyStudyBuilder setReportUuid(UUID reportUuid) {
            this.reportUuid = reportUuid;
            return this;
        }

        public CreateDummyStudyBuilder setLoadFlowParametersUuid(UUID loadFlowParametersUuid) {
            this.loadFlowParametersUuid = loadFlowParametersUuid;
            return this;
        }

        public CreateDummyStudyBuilder setShortCircuitParametersUuid(UUID shortCircuitParametersUuid) {
            this.shortCircuitParametersUuid = shortCircuitParametersUuid;
            return this;
        }

        public CreateDummyStudyBuilder setSecurityAnalysisParametersUuid(UUID securityAnalysisParametersUuid) {
            this.securityAnalysisParametersUuid = securityAnalysisParametersUuid;
            return this;
        }

        public CreateDummyStudyBuilder setSensitivityParametersUuid(UUID sensitivityParametersUuid) {
            this.sensitivityParametersUuid = sensitivityParametersUuid;
            return this;
        }

        public CreateDummyStudyBuilder setStateEstimationParametersUuid(UUID stateEstimationParametersUuid) {
            this.stateEstimationParametersUuid = stateEstimationParametersUuid;
            return this;
        }

        public CreateDummyStudyBuilder setPccMinParametersUuid(UUID pccMinParametersUuid) {
            this.pccMinParametersUuid = pccMinParametersUuid;
            return this;
        }

        public CreateDummyStudyBuilder setAsymmetricalLoadParametersUuid(UUID asymmetricalLoadParametersUuid) {
            this.asymmetricalLoadParametersUuid = asymmetricalLoadParametersUuid;
            return this;
        }

        public StudyEntity build() {
            StudyEntity studyEntity = StudyEntity.builder().id(UUID.randomUUID())
                    .loadFlowParametersUuid(loadFlowParametersUuid)
                    .shortCircuitParametersUuid(shortCircuitParametersUuid)
                    .securityAnalysisParametersUuid(securityAnalysisParametersUuid)
                    .sensitivityAnalysisParametersUuid(sensitivityParametersUuid)
                    .stateEstimationParametersUuid(stateEstimationParametersUuid)
                    .pccMinParametersUuid(pccMinParametersUuid)
                    .asymmetricalLoadParametersUuid(asymmetricalLoadParametersUuid)
                    .build();
            RootNetworkEntity rootNetworkEntity = RootNetworkEntity.builder()
                    .id(UUID.randomUUID()).name("rootNetworkName").tag("dum")
                    .caseFormat(caseFormat).caseUuid(caseUuid).caseName(caseName)
                    .networkId(networkId).networkUuid(networkUuid).reportUuid(reportUuid)
                    .build();
            studyEntity.addRootNetwork(rootNetworkEntity);
            return studyEntity;
        }
    }

    public static StudyEntity createDummyStudy(UUID networkUuid, String networkId, UUID caseUuid, String caseFormat, String caseName, UUID reportUuid,
                                               UUID loadFlowParametersUuid,
                                               UUID shortCircuitParametersUuid,
                                               UUID securityAnalysisParametersUuid,
                                               UUID sensitivityParametersUuid,
                                               UUID stateEstimationParametersUuid,
                                               UUID pccMinParametersUuid) {
        StudyEntity studyEntity = StudyEntity.builder().id(UUID.randomUUID())
                .loadFlowParametersUuid(loadFlowParametersUuid)
                .shortCircuitParametersUuid(shortCircuitParametersUuid)
                .securityAnalysisParametersUuid(securityAnalysisParametersUuid)
                .sensitivityAnalysisParametersUuid(sensitivityParametersUuid)
                .stateEstimationParametersUuid(stateEstimationParametersUuid)
                .pccMinParametersUuid(pccMinParametersUuid)
                .build();
        RootNetworkEntity rootNetworkEntity = RootNetworkEntity.builder().id(UUID.randomUUID()).name("rootNetworkName").tag("dum").caseFormat(caseFormat).caseUuid(caseUuid).caseName(caseName).networkId(networkId).networkUuid(networkUuid).reportUuid(reportUuid).build();
        studyEntity.addRootNetwork(rootNetworkEntity);
        return studyEntity;
    }

    public static StudyEntity createDummyStudy(UUID networkUuid, UUID caseUuid, String caseName, String caseFormat, UUID reportUuid) {
        StudyEntity studyEntity = StudyEntity.builder().id(UUID.randomUUID())
            //            .shortCircuitParametersUuid(UUID.randomUUID())
            .build();
        studyEntity.addRootNetwork(RootNetworkEntity.builder().id(UUID.randomUUID()).name("rootNetworkName").tag("dum").caseFormat(caseFormat).caseUuid(caseUuid).caseName(caseName).networkId("netId").networkUuid(networkUuid).reportUuid(reportUuid).build());

        return studyEntity;
    }

    public static NetworkModificationNode createModificationNodeInfo(String name) {
        return NetworkModificationNode.builder()
            .name(name)
            .description("")
            .modificationGroupUuid(UUID.randomUUID())
            .children(Collections.emptyList()).build();
    }

    /**
     * Runs guarded actions straight through, for tests whose node uuids have no activity rows: the
     * activity insert would otherwise fail on its foreign keys. The rules themselves are covered by
     * NodeActivityRulesTest.
     */
    public static void bypassNodeActivities(AbstractNodeActivityRunnerService nodeActivityService) {
        Answer<Object> runIt = invocation -> {
            invocation.getArgument(invocation.getArguments().length - 1, Runnable.class).run();
            return null;
        };
        Answer<Object> supplyIt = invocation ->
            invocation.getArgument(invocation.getArguments().length - 1, Supplier.class).get();

        doAnswer(runIt).when(nodeActivityService).runWith(any(), any(), any(), anyList(), any(Runnable.class));
        doAnswer(supplyIt).when(nodeActivityService).runWith(any(), any(), any(), anyList(), any(Supplier.class));
        doAnswer(supplyIt).when(nodeActivityService).runWith(any(), any(), anyList(), any(Supplier.class));
    }

    /** Node activity notifications interleave with every other study update, so reads for anything else skip them. */
    public static Message<byte[]> receiveStudyUpdate(OutputDestination output, String destination) {
        return receiveStudyUpdate(output, destination, MESSAGE_TIMEOUT);
    }

    public static Message<byte[]> receiveStudyUpdate(OutputDestination output, String destination, long timeout) {
        Message<byte[]> message = output.receive(timeout, destination);
        while (message != null && NotificationService.UPDATE_NODE_ACTIVITIES
                .equals(message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE))) {
            message = output.receive(timeout, destination);
        }
        return message;
    }

    public static Message<byte[]> receiveNetworkModificationUpdate(OutputDestination output, String destination, long timeout) {
        Message<byte[]> message = output.receive(timeout, destination);
        while (message != null && NotificationService.MODIFICATIONS_UPDATING_FINISHED
                .equals(message.getHeaders().get(NotificationService.HEADER_UPDATE_TYPE))) {
            message = output.receive(timeout, destination);
        }
        return message;
    }

    @SuppressWarnings("checkstyle:IllegalCatch")
    public static void assertQueuesEmptyThenClear(List<String> destinations, OutputDestination output) {
        try {
            destinations.forEach(destination -> assertNull(receiveStudyUpdate(output, destination, TIMEOUT), "Should not be any messages in queue " + destination + " : "));
        } catch (NullPointerException e) {
            // Ignoring
        } finally {
            output.clear(); // purge in order to not fail the other tests
        }
    }

    @SuppressWarnings("checkstyle:IllegalCatch")
    public static void assertServerRequestsEmptyThenShutdown(MockWebServer server) throws UncheckedInterruptedException {
        try {
            assertNull(getRequestsDone(1, server), "Should not be any http requests : ");
        } catch (NullPointerException e) {
            // ignoring
        }
    }

    public static final String CONTAINERS_REFERENCE_MODIFICATIONS_URL_PATH = "/v1/containers/reference-modifications";

    private static void removeModificationReferenceHoldersRequests(WireMockServer wireMockServer) {
        wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathEqualTo(CONTAINERS_REFERENCE_MODIFICATIONS_URL_PATH)).build());
    }

    public static void assertWiremockServerRequestsEmptyThenShutdown(WireMockServer wireMockServer) throws UncheckedInterruptedException {
        try {
            removeModificationReferenceHoldersRequests(wireMockServer);
            wireMockServer.checkForUnmatchedRequests(); // requests no matched ? (it returns an exception if a request was not matched by wireMock, but does not complain if it was not verified by 'verify')
            // Remove quota operation consume/release requests that are auto-stubbed and do not need explicit verification
            wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathMatching(UserAdminServerStubs.QUOTA_CONSUME_URL_PATTERN)).build());
            wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathMatching(UserAdminServerStubs.QUOTA_RELEASE_URL_PATTERN)).build());
            wireMockServer.removeServeEventsMatching(WireMock.getRequestedFor(WireMock.urlPathMatching(UserAdminServerStubs.QUOTA_STATE_URL_PATTERN)).build());
            // Remove the root network tags checks on the shared modifications, auto-stubbed as well
            wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathEqualTo(WireMockStubs.ROOT_NETWORK_TAGS_AUTHORIZED_URL)).build());
            var requests = wireMockServer.findAll(WireMock.anyRequestedFor(WireMock.anyUrl()));
            assertEquals(0, requests.size(), "Unverified WireMock requests found:\n" + requests.stream()
                .map(r -> "URL: " + r.getUrl() + ", Method: " + r.getMethod() + ", Body: " + r.getBodyAsString() + ", Params: " + r.getQueryParams())
                .collect(Collectors.joining("\n")));
        } finally {
            wireMockServer.stop();
        }
    }

    public static void assertWiremockServerRequestsEmptyThenClear(WireMockServer wireMockServer) throws UncheckedInterruptedException {
        try {
            removeModificationReferenceHoldersRequests(wireMockServer);
            wireMockServer.checkForUnmatchedRequests();
            // Remove quota operation consume/release requests that are auto-stubbed and do not need explicit verification
            wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathMatching(UserAdminServerStubs.QUOTA_CONSUME_URL_PATTERN)).build());
            wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathMatching(UserAdminServerStubs.QUOTA_RELEASE_URL_PATTERN)).build());
            // Remove the root network tags checks on the shared modifications, auto-stubbed as well
            wireMockServer.removeServeEventsMatching(WireMock.postRequestedFor(WireMock.urlPathEqualTo(WireMockStubs.ROOT_NETWORK_TAGS_AUTHORIZED_URL)).build());
            assertEquals(0, wireMockServer.findAll(WireMock.anyRequestedFor(WireMock.anyUrl())).size());
        } finally {
            wireMockServer.resetAll();
        }
    }

    public static String resourceToString(String resource) throws IOException {
        String content = new String(ByteStreams.toByteArray(TestUtils.class.getResourceAsStream(resource)), StandardCharsets.UTF_8);
        return StringUtils.replaceWhitespaceCharacters(content, "");
    }

    public static Buffer getBinaryAsBuffer(byte[] binary) {
        Buffer buf = new Buffer();
        buf.write(binary);
        return buf;
    }

    public static void checkReports(List<Report> reports, List<Report> expectedReports) {
        reports.forEach(r -> assertThat(r, new MatcherReport(expectedReports.get(reports.indexOf(r)))));
    }

    public static void assertStudyException(ThrowableAssert.ThrowingCallable throwingCallable, StudyBusinessErrorCode type, String message) {
        ThrowableAssertAlternative<StudyException> throwableAssert = Assertions.assertThatExceptionOfType(StudyException.class)
                .isThrownBy(throwingCallable);
        throwableAssert.extracting("errorCode").isEqualTo(type);
        Optional.ofNullable(message).ifPresent(throwableAssert::withMessage);
    }

    public static void synchronizeStudyServerExecutionService(StudyServerExecutionService studyServerExecutionService) {
        doAnswer((Answer<CompletableFuture>) invocation -> {
            CompletableFuture completableFuture = (CompletableFuture) invocation.callRealMethod();
            try {
                completableFuture.get();
            } catch (ExecutionException e) { // in complete async mode we ignore exception (log only)
            }
            return completableFuture;
        }).when(studyServerExecutionService).runAsync(any(Runnable.class));
    }

    public static void checkUpdateTypeMessageReceived(UUID studyUuid, UUID nodeUuid, String updateType, OutputDestination output, String destination) {
        // assert that the broker message has been sent for updating updateType
        Message<byte[]> messageStatus = receiveStudyUpdate(output, destination);
        assertEquals("", new String(messageStatus.getPayload()));
        MessageHeaders headersStatus = messageStatus.getHeaders();
        assertEquals(studyUuid, headersStatus.get(NotificationService.HEADER_STUDY_UUID));
        if (nodeUuid != null) {
            assertEquals(nodeUuid, headersStatus.get(NotificationService.HEADER_NODE));
        }
        assertEquals(updateType, headersStatus.get(NotificationService.HEADER_UPDATE_TYPE));
    }

    public static void checkUpdateStatusMessagesReceived(UUID studyUuid, UUID nodeUuid, OutputDestination output) {
        checkUpdateTypeMessageReceived(studyUuid, nodeUuid, UPDATE_TYPE_ALL_COMPUTATION_STATUS, output, STUDY_UPDATE_DESTINATION);
    }
}
