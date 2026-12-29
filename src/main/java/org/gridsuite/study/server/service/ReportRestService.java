/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.*;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class ReportRestService {
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private String reportServerBaseUri;

    public ReportRestService(@Value("${gridsuite.services.report-server.base-uri:http://report-server/}") String reportServerBaseUri,
                             RestClient restClient, ObjectMapper objectMapper) {
        this.reportServerBaseUri = reportServerBaseUri;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    public void setReportServerBaseUri(String uri) {
        reportServerBaseUri = uri;
    }

    private String reportsUri() {
        return reportServerBaseUri + DELIMITER + REPORT_API_VERSION + DELIMITER + "reports" + DELIMITER;
    }

    public Report getReport(@NonNull UUID id, @NonNull String defaultName, Set<String> severityLevels) {
        String path = UriComponentsBuilder.fromPath("{id}").queryParam(QUERY_PARAM_REPORT_DEFAULT_NAME, defaultName)
                .queryParam(QUERY_PARAM_REPORT_SEVERITY_LEVEL, severityLevels).buildAndExpand(id).toUriString();
        return restClient.get().uri(reportsUri() + path).headers(h -> h.setContentType(MediaType.APPLICATION_JSON))
                .retrieve().body(new ParameterizedTypeReference<Report>() { });
    }

    public void deleteReports(@NonNull List<UUID> reportUuids) {
        String path = UriComponentsBuilder.fromPath("reports").toUriString();
        restClient.method(HttpMethod.DELETE).uri(reportServerBaseUri + DELIMITER + REPORT_API_VERSION + DELIMITER + path)
                .contentType(MediaType.APPLICATION_JSON).body(reportUuids).retrieve().toBodilessEntity();
    }

    public ReportPage getPagedReportLogs(@NonNull List<UUID> reportIds, String messageFilter, Set<String> severityLevels,
                                         boolean paged, Pageable pageable) {
        var uriBuilder = reportIds.size() == 1 ? UriComponentsBuilder.fromPath("{id}/logs")
                : UriComponentsBuilder.fromPath("logs").queryParam("reportIds", reportIds);
        if (paged) {
            uriBuilder.queryParam("paged", true).queryParam("page", pageable.getPageNumber()).queryParam("size", pageable.getPageSize());
        }
        if (severityLevels != null && !severityLevels.isEmpty()) {
            uriBuilder.queryParam(QUERY_PARAM_REPORT_SEVERITY_LEVEL, severityLevels);
        }
        if (!StringUtil.isBlank(messageFilter)) {
            uriBuilder.queryParam(QUERY_PARAM_MESSAGE_FILTER, URLEncoder.encode(messageFilter, StandardCharsets.UTF_8));
        }
        String path = reportIds.size() == 1 ? uriBuilder.buildAndExpand(reportIds.get(0)).toUriString() : uriBuilder.build().toUriString();
        return restClient.get().uri(reportsUri() + path).headers(h -> h.setContentType(MediaType.APPLICATION_JSON))
                .retrieve().body(new ParameterizedTypeReference<ReportPage>() { });
    }

    public UUID duplicateReport(@NonNull UUID id) {
        String path = UriComponentsBuilder.fromPath("{id}/duplicate").buildAndExpand(id).toUriString();
        return restClient.post().uri(reportsUri() + path).contentType(MediaType.APPLICATION_JSON).retrieve().body(UUID.class);
    }

    public Set<String> getReportAggregatedSeverities(@NonNull UUID id) {
        String path = UriComponentsBuilder.fromPath("{id}/aggregated-severities").buildAndExpand(id).toUriString();
        return restClient.get().uri(reportsUri() + path).headers(h -> h.setContentType(MediaType.APPLICATION_JSON))
                .retrieve().body(new ParameterizedTypeReference<Set<String>>() { });
    }

    public String getSearchTermMatches(@NonNull List<UUID> reportIds, Set<String> severityLevels, String messageFilter,
                                       @NonNull String searchTerm, int pageSize) {
        var uriBuilder = reportIds.size() == 1 ? UriComponentsBuilder.fromPath("{id}/logs/search")
                : UriComponentsBuilder.fromPath("logs/search").queryParam("reportIds", reportIds);
        uriBuilder.queryParam("searchTerm", searchTerm).queryParam("pageSize", pageSize);
        if (severityLevels != null && !severityLevels.isEmpty()) {
            uriBuilder.queryParam(QUERY_PARAM_REPORT_SEVERITY_LEVEL, severityLevels);
        }
        if (!StringUtil.isBlank(messageFilter)) {
            uriBuilder.queryParam(QUERY_PARAM_MESSAGE_FILTER, URLEncoder.encode(messageFilter, StandardCharsets.UTF_8));
        }
        String path = reportIds.size() == 1 ? uriBuilder.buildAndExpand(reportIds.get(0)).toUriString() : uriBuilder.build().toUriString();
        return restClient.get().uri(reportsUri() + path).headers(h -> h.setContentType(MediaType.APPLICATION_JSON))
                .retrieve().body(String.class);
    }

    public void sendReport(UUID reportUuid, ReportNode reportNode) {
        String path = UriComponentsBuilder.fromPath("{reportUuid}").buildAndExpand(reportUuid).toUriString();
        try {
            String serializedNode = objectMapper.writeValueAsString(reportNode);
            restClient.put().uri(reportsUri() + path).contentType(MediaType.APPLICATION_JSON).body(serializedNode)
                    .retrieve().toEntity(ReportNode.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Impossible to serialize report node", e);
        }
    }
}
