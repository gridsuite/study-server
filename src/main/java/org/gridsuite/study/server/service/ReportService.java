/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.powsybl.commons.report.ReportNode;
import lombok.NonNull;
import org.apache.poi.util.StringUtil;
import org.gridsuite.study.server.dto.Report;
import org.gridsuite.study.server.dto.ReportPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_MESSAGE_FILTER;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_REPORT_DEFAULT_NAME;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_REPORT_SEVERITY_LEVEL;
import static org.gridsuite.study.server.StudyConstants.REPORT_API_VERSION;

/**
 * @author Slimane amar <slimane.amar at rte-france.com>
 */
@Service
public class ReportService {

    private static final String DELIMITER = "/";

    private String reportServerBaseUri;

    private final RestClient restClient;

    private final ObjectMapper objectMapper;

    private static final Logger LOGGER = LoggerFactory.getLogger(ReportService.class);

    @Autowired
    public ReportService(@Value("${gridsuite.services.report-server.base-uri:http://report-server/}") String reportServerBaseUri,
                         RestClient restClient, ObjectMapper objectMapper) {
        this.reportServerBaseUri = reportServerBaseUri;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    public void setReportServerBaseUri(String reportServerBaseUri) {
        this.reportServerBaseUri = reportServerBaseUri;
    }

    private String getReportsServerURI() {
        return this.reportServerBaseUri + DELIMITER + REPORT_API_VERSION + DELIMITER + "reports" + DELIMITER;
    }

    public Report getReport(@NonNull UUID id, @NonNull String defaultName, Set<String> severityLevels) {
        var uriBuilder = UriComponentsBuilder.fromPath("{id}")
                .queryParam(QUERY_PARAM_REPORT_DEFAULT_NAME, defaultName)
                .queryParam(QUERY_PARAM_REPORT_SEVERITY_LEVEL, severityLevels);
        var path = uriBuilder.buildAndExpand(id).toUriString();
        return restClient.get().uri(this.getReportsServerURI() + path)
            .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
            .retrieve().body(new ParameterizedTypeReference<Report>() { });
    }

    public void deleteReports(@NonNull List<UUID> reportsUuids) {
        if (reportsUuids.isEmpty()) {
            return;
        }
        var path = UriComponentsBuilder.fromPath("reports").toUriString();

        try {
            restClient.method(HttpMethod.DELETE)
                .uri(this.reportServerBaseUri + DELIMITER + REPORT_API_VERSION + DELIMITER + path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(reportsUuids)
                .retrieve().toBodilessEntity();
        } catch (Exception e) {
            LOGGER.error("Error while deleting reports : {}", e.getMessage());
        }
    }

    public ReportPage getPagedReportLogs(@NonNull UUID id, String messageFilter, Set<String> severityLevels, boolean paged, Pageable pageable) {
        return getPagedMultipleReportLogs(List.of(id), messageFilter, severityLevels, paged, pageable);
    }

    public ReportPage getPagedMultipleReportLogs(@NonNull List<UUID> reportIds, String messageFilter, Set<String> severityLevels, boolean paged, Pageable pageable) {
        var uriBuilder = reportIds.size() == 1
            ? UriComponentsBuilder.fromPath("{id}/logs")
            : UriComponentsBuilder.fromPath("logs").queryParam("reportIds", reportIds);

        if (paged) {
            uriBuilder.queryParam("paged", paged)
                    .queryParam("page", pageable.getPageNumber())
                    .queryParam("size", pageable.getPageSize());
        }

        if (severityLevels != null && !severityLevels.isEmpty()) {
            uriBuilder.queryParam(QUERY_PARAM_REPORT_SEVERITY_LEVEL, severityLevels);
        }

        if (!StringUtil.isBlank(messageFilter)) {
            uriBuilder.queryParam(QUERY_PARAM_MESSAGE_FILTER, URLEncoder.encode(messageFilter, StandardCharsets.UTF_8));
        }

        var path = reportIds.size() == 1
            ? uriBuilder.buildAndExpand(reportIds.get(0)).toUriString()
            : uriBuilder.buildAndExpand().toUriString();

        return restClient.get().uri(this.getReportsServerURI() + path)
            .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
            .retrieve().body(new ParameterizedTypeReference<ReportPage>() { });
    }

    public UUID duplicateReport(@NonNull UUID id) {
        var path = UriComponentsBuilder.fromPath("{id}/duplicate").buildAndExpand(id).toUriString();
        try {
            return restClient.post().uri(this.getReportsServerURI() + path)
                .contentType(MediaType.APPLICATION_JSON)
                .retrieve().body(UUID.class);
        } catch (Exception e) {
            LOGGER.error("Error while duplicating report : {}", e.getMessage());
            return UUID.randomUUID();
        }
    }

    public Set<String> getReportAggregatedSeverities(@NonNull UUID id) {
        var path = UriComponentsBuilder.fromPath("{id}/aggregated-severities").buildAndExpand(id).toUriString();
        return restClient.get().uri(this.getReportsServerURI() + path)
            .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
            .retrieve().body(new ParameterizedTypeReference<Set<String>>() { });
    }

    public String getSearchTermMatchesInFilteredLogs(
        @NonNull UUID reportId,
        Set<String> severityLevels,
        String messageFilter,
        @NonNull String searchTerm,
        int pageSize
    ) {
        return getSearchTermMatchesInMultipleFilteredLogs(List.of(reportId), severityLevels, messageFilter, searchTerm, pageSize);
    }

    /** Builds a strictly encoded report-server URI while preserving the message-filter decoding contract. */
    public String getSearchTermMatchesInMultipleFilteredLogs(
        @NonNull List<UUID> reportIds,
        Set<String> severityLevels,
        String messageFilter,
        @NonNull String searchTerm,
        int pageSize
    ) {
        Map<String, Object> uriVariables = new HashMap<>();
        var uriBuilder = UriComponentsBuilder.fromUriString(this.getReportsServerURI());
        if (reportIds.size() == 1) {
            uriBuilder.path("{id}/logs/search");
            uriVariables.put("id", reportIds.getFirst());
        } else {
            uriBuilder.path("logs/search").queryParam("reportIds", reportIds);
        }

        uriBuilder.queryParam("searchTerm", "{searchTerm}")
                .queryParam("pageSize", pageSize);
        uriVariables.put("searchTerm", searchTerm);

        if (severityLevels != null && !severityLevels.isEmpty()) {
            uriBuilder.queryParam(QUERY_PARAM_REPORT_SEVERITY_LEVEL, severityLevels);
        }
        if (!StringUtil.isBlank(messageFilter)) {
            uriBuilder.queryParam(QUERY_PARAM_MESSAGE_FILTER, "{message}");
            uriVariables.put("message", URLEncoder.encode(messageFilter, StandardCharsets.UTF_8));
        }

        URI uri = uriBuilder.encode().buildAndExpand(uriVariables).toUri();

        return restClient.get().uri(uri)
            .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
            .retrieve().body(String.class);
    }

    public void sendReport(UUID reportUuid, ReportNode reportNode) {
        var path = UriComponentsBuilder.fromPath("{reportUuid}")
            .buildAndExpand(reportUuid)
            .toUriString();
        String serializedNode;
        try {
            serializedNode = objectMapper.writeValueAsString(reportNode);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Impossible to serialize report node", error);
        }
        restClient.put().uri(this.getReportsServerURI() + path)
            .contentType(MediaType.APPLICATION_JSON)
            .body(serializedNode)
            .retrieve().toEntity(ReportNode.class);
    }
}
