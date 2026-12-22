/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.studycontroller;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.junit5.StartStop;
import okhttp3.Headers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies log-search query decoding across both HTTP hops. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportLogSearchEncodingTest extends StudyTestBase {

    private static final String MESSAGE_FILTER = "A&B + %41 {filter} répartition";

    @LocalServerPort
    private int port;
    @StartStop
    final MockWebServer reportServer = new MockWebServer();

    private final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    /** Supplies independent search-term cases plus message-filter cases on both report routes. */
    private static Stream<Arguments> encodedSearchTerms() {
        Stream<Arguments> termsWithoutMessageFilter = Stream.of("#test", "{test}", "A&B", "A+B", "|x|", "répartition", "logs/search")
            .flatMap(searchTerm -> Stream.of(Arguments.of(searchTerm, true, null), Arguments.of(searchTerm, false, null)));
        Stream<Arguments> messageFilterCases = Stream.of(true, false)
            .map(withReportId -> Arguments.of("French", withReportId, MESSAGE_FILTER));
        return Stream.concat(termsWithoutMessageFilter, messageFilterCases);
    }

    /** Closes the per-test client and restores the WireMock URI set by the base fixture. */
    @AfterEach
    void restoreReportServerBaseUri() {
        httpClient.close();
        reportService.setReportServerBaseUri(wireMockServer.baseUrl());
    }

    /** Checks independent search-term cases and a dedicated complex message-filter case. */
    @ParameterizedTest
    @MethodSource("encodedSearchTerms")
    void searchTermSurvivesBothHttpHops(String searchTerm, boolean withReportId, String messageFilter) throws Exception {
        UUID studyUuid = createStudyWithStubs("userId", CASE_UUID);
        UUID rootNetworkUuid = studyTestUtils.getOneRootNetworkUuid(studyUuid);
        UUID rootNodeUuid = getRootNodeUuid(studyUuid);
        var searchNode = networkModificationTreeService.getStudyTree(studyUuid, null).getChildren().getFirst();
        UUID searchNodeUuid = searchNode.getId();
        UUID reportId = networkModificationTreeService.getReportUuid(searchNodeUuid, rootNetworkUuid).orElseThrow();
        List<String> reportIds = List.of(
            networkModificationTreeService.getReportUuid(rootNodeUuid, rootNetworkUuid).orElseThrow().toString(),
            reportId.toString()
        );
        useMockReportServer();
        reportServer.enqueue(new MockResponse(200, Headers.of("Content-Type", MediaType.APPLICATION_JSON_VALUE), "[]"));

        HttpResponse<byte[]> response = httpClient.send(HttpRequest.newBuilder(searchUri(studyUuid, rootNetworkUuid, searchNodeUuid, reportId,
                searchTerm, withReportId, messageFilter)).timeout(Duration.ofSeconds(30)).GET().build(),
            HttpResponse.BodyHandlers.ofByteArray());

        RecordedRequest request = reportServer.takeRequest(5, TimeUnit.SECONDS);
        assertThat(response.statusCode())
            .as("Study-server response body: " + new String(response.body(), StandardCharsets.UTF_8) + "; report-server request: " + request)
            .isEqualTo(200);
        assertThat(request).isNotNull();
        assertThat(request.getUrl().encodedPath()).isEqualTo(withReportId
            ? "/v1/reports/" + reportId + "/logs/search"
            : "/v1/reports/logs/search");
        assertThat(request.getUrl().queryParameter("searchTerm")).isEqualTo(searchTerm);
        assertThat(request.getUrl().queryParameter("pageSize")).isEqualTo("30");
        assertThat(request.getUrl().queryParameterValues("severityLevels")).containsExactlyInAnyOrder("WARN", "INFO");
        if (messageFilter == null) {
            assertThat(request.getUrl().queryParameterNames()).doesNotContain("message");
        } else {
            assertThat(request.getUrl().queryParameter("message")).isEqualTo(URLEncoder.encode(messageFilter, StandardCharsets.UTF_8));
        }
        if (withReportId) {
            assertThat(request.getUrl().queryParameterNames()).containsExactlyInAnyOrderElementsOf(
                messageFilter == null
                    ? List.of("searchTerm", "pageSize", "severityLevels")
                    : List.of("searchTerm", "pageSize", "severityLevels", "message"));
        } else {
            assertThat(request.getUrl().queryParameterValues("reportIds")).containsExactlyInAnyOrderElementsOf(reportIds);
            assertThat(request.getUrl().queryParameterNames()).containsExactlyInAnyOrderElementsOf(
                messageFilter == null
                    ? List.of("reportIds", "searchTerm", "pageSize", "severityLevels")
                    : List.of("reportIds", "searchTerm", "pageSize", "severityLevels", "message"));
        }
        assertThat(request.getUrl().fragment()).isNull();
        assertThat(reportServer.getRequestCount()).isEqualTo(1);
    }

    /** Redirects only the search request, after study setup has used the shared WireMock stubs. */
    private void useMockReportServer() {
        reportService.setReportServerBaseUri(reportServer.url("").toString().replaceAll("/$", ""));
    }

    /** Builds a real inbound query, omitting the optional message filter when absent. */
    private URI searchUri(UUID studyUuid, UUID rootNetworkUuid, UUID nodeUuid, UUID reportId, String searchTerm, boolean withReportId, String messageFilter) {
        String query = "?searchTerm=" + browserEncode(searchTerm) + "&pageSize=30&severityLevels=WARN&severityLevels=INFO";
        if (messageFilter != null) {
            query += "&message=" + URLEncoder.encode(messageFilter, StandardCharsets.UTF_8);
        }
        if (withReportId) {
            query += "&reportId=" + reportId;
        }
        return URI.create("http://localhost:" + port + "/v1/studies/" + studyUuid + "/root-networks/" + rootNetworkUuid + "/nodes/"
            + nodeUuid + "/report/logs/search" + query);
    }

    /** Encodes values like encodeURIComponent, whose spaces are represented as %20 rather than +. */
    private static String browserEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
