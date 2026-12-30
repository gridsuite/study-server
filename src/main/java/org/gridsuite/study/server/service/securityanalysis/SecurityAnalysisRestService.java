/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.securityanalysis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.gridsuite.study.server.dto.NodeReceiver;
import org.gridsuite.study.server.dto.ReportInfos;
import org.gridsuite.study.server.dto.RunSecurityAnalysisParametersInfos;
import org.gridsuite.study.server.dto.SecurityAnalysisStatus;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.service.RemoteServicesInspector;
import org.gridsuite.study.server.service.common.AbstractComputationRestService;
import org.gridsuite.study.server.service.common.ComputationParameters;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import static org.gridsuite.study.server.StudyConstants.*;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.*;
import static org.gridsuite.study.server.service.StudyService.*;
import static org.gridsuite.study.server.service.client.RemoteServiceName.SECURITY_ANALYSIS_SERVER;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */
@Service
public class SecurityAnalysisRestService extends AbstractComputationRestService implements ComputationParameters {

    public void deleteAllResults() {
        deleteAllRemoteResults(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/supervision/results");
    }

    static final String RESULT_UUID = "resultUuid";

    private static final String PARAMETERS_URI = "/parameters/{parametersUuid}";

    private final ObjectMapper objectMapper;

    @Autowired
    public SecurityAnalysisRestService(@Value("${gridsuite.services.security-analysis-server.base-uri:http://security-analysis-server/}") String securityAnalysisServerBaseUri,
                                       RemoteServicesInspector remoteServicesInspector,
                                       ObjectMapper objectMapper, RestClient restClient) {
        super(securityAnalysisServerBaseUri, restClient, remoteServicesInspector, SECURITY_ANALYSIS_SERVER);
        this.objectMapper = objectMapper;
    }

    public String getSecurityAnalysisResult(UUID resultUuid, UUID networkUuid, String variantId, SecurityAnalysisResultType resultType, String filters, String globalFilters, Pageable pageable) {
        if (resultUuid == null) {
            return null;
        }

        UriComponentsBuilder pathBuilder = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/results/{resultUuid}/" + getPagedPathFromResultType(resultType))
            .queryParam(QUERY_PARAM_PAGE, pageable.getPageNumber())
            .queryParam(QUERY_PARAM_SIZE, pageable.getPageSize());

        addFiltersAndSortToQueryParams(pathBuilder, networkUuid, variantId, filters, globalFilters, pageable.getSort());
        String path = pathBuilder.buildAndExpand(resultUuid).toUriString();

        return restClient.get().uri(baseUri + path)
            .retrieve().body(String.class);
    }

    public ResponseEntity<byte[]> getSecurityAnalysisResultCsv(UUID resultUuid, UUID networkUuid, String variantId,
                                                               SecurityAnalysisResultType resultType, String globalFilters,
                                                               String filters, Sort sort, String csvTranslations) {
        Objects.requireNonNull(csvTranslations);
        if (resultUuid == null) {
            throw new StudyException(NOT_FOUND, "Result for security analysis not found");
        }

        UriComponentsBuilder pathBuilder = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/results/{resultUuid}/" + getExportPathFromResultType(resultType));

        addFiltersAndSortToQueryParams(pathBuilder, networkUuid, variantId, filters, globalFilters, sort);
        String path = pathBuilder.buildAndExpand(resultUuid).toUriString();

        return restClient.post().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON)
            .body(csvTranslations)
            .retrieve().toEntity(byte[].class);
    }

    private String getPagedPathFromResultType(SecurityAnalysisResultType resultType) {
        return switch (resultType) {
            case NMK_CONTINGENCIES -> "nmk-contingencies-result/paged";
            case NMK_LIMIT_VIOLATIONS -> "nmk-constraints-result/paged";
            case NMK_CUT_OFF_POWER -> "nmk-cut-off-power-result/paged";
            case N -> "n-result";
        };
    }

    private String getExportPathFromResultType(SecurityAnalysisResultType resultType) {
        return switch (resultType) {
            case NMK_CONTINGENCIES -> "nmk-contingencies-result/csv";
            case NMK_LIMIT_VIOLATIONS -> "nmk-constraints-result/csv";
            case NMK_CUT_OFF_POWER -> "nmk-cut-off-power-result/csv";
            case N -> "n-result/csv";
        };
    }

    private void addFiltersAndSortToQueryParams(UriComponentsBuilder pathBuilder, UUID networkUuid, String variantId, String filters, String globalFilters, Sort sort) {
        if (filters != null && !filters.isEmpty()) {
            pathBuilder.queryParam(QUERY_PARAM_FILTERS, URLEncoder.encode(filters, StandardCharsets.UTF_8));
        }
        if (!StringUtils.isEmpty(globalFilters)) {
            pathBuilder.queryParam(QUERY_PARAM_GLOBAL_FILTERS, URLEncoder.encode(globalFilters, StandardCharsets.UTF_8));
            pathBuilder.queryParam(QUERY_PARAM_NETWORK_UUID, networkUuid);
            if (!StringUtils.isBlank(variantId)) {
                pathBuilder.queryParam(QUERY_PARAM_VARIANT_ID, variantId);
            }
        }
        for (Sort.Order order : sort) {
            pathBuilder.queryParam(QUERY_PARAM_SORT, order.getProperty() + "," + order.getDirection());
        }
    }

    public UUID runSecurityAnalysis(UUID networkUuid, String variantId, RunSecurityAnalysisParametersInfos parametersInfos, ReportInfos reportInfos, String receiver, String userId) {
        var uriComponentsBuilder = UriComponentsBuilder
                .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/networks/{networkUuid}/run-and-save")
                .queryParam("reportUuid", reportInfos.reportUuid().toString())
                .queryParam("reporterId", reportInfos.nodeUuid())
                .queryParam("reportType", ReportType.SECURITY_ANALYSIS.reportKey);
        if (!StringUtils.isBlank(variantId)) {
            uriComponentsBuilder.queryParam(QUERY_PARAM_VARIANT_ID, variantId);
        }
        if (parametersInfos.getSecurityAnalysisParametersUuid() != null) {
            uriComponentsBuilder.queryParam("parametersUuid", parametersInfos.getSecurityAnalysisParametersUuid());
        }
        if (parametersInfos.getLoadFlowParametersUuid() != null) {
            uriComponentsBuilder.queryParam("loadFlowParametersUuid", parametersInfos.getLoadFlowParametersUuid());
        }
        var path = uriComponentsBuilder.queryParam(QUERY_PARAM_RECEIVER, receiver).buildAndExpand(networkUuid).toUriString();

        return restClient.post().uri(baseUri + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .retrieve().body(UUID.class);
    }

    public void stopSecurityAnalysis(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, UUID resultUuid, String userId) {
        Objects.requireNonNull(studyUuid);
        Objects.requireNonNull(nodeUuid);
        Objects.requireNonNull(userId);

        if (resultUuid == null) {
            return;
        }

        String receiver;
        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NodeReceiver(nodeUuid, rootNetworkUuid)),
                    StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        String path = UriComponentsBuilder
                .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/results/{resultUuid}/stop")
                .queryParam(QUERY_PARAM_RECEIVER, receiver).buildAndExpand(resultUuid).toUriString();

        restClient.put().uri(baseUri + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .retrieve().toBodilessEntity();
    }

    public SecurityAnalysisStatus getSecurityAnalysisStatus(UUID resultUuid) {

        if (resultUuid == null) {
            return null;
        }

        String path = UriComponentsBuilder
            .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/results/{resultUuid}/status")
            .buildAndExpand(resultUuid).toUriString();

        return restClient.get().uri(baseUri + path)
            .retrieve().body(SecurityAnalysisStatus.class);
    }

    public void deleteResults(List<UUID> resultsUuids) {
        deleteCalculationResults(resultsUuids, DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/results", restClient, baseUri);
    }

    public Integer getSecurityAnalysisResultsCount() {
        String path = UriComponentsBuilder
            .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/supervision/results-count").toUriString();
        return restClient.get().uri(baseUri + path)
            .retrieve().body(Integer.class);
    }

    public void invalidateSaStatus(List<UUID> uuids) {
        if (!uuids.isEmpty()) {
            String path = UriComponentsBuilder
                    .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/results/invalidate-status")
                    .queryParam(RESULT_UUID, uuids).build().toUriString();

            restClient.put().uri(baseUri + path)
                .retrieve().toBodilessEntity();
        }
    }

    public void updateSecurityAnalysisParameters(UUID parametersUuid, String parameters) {
        var uriBuilder = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters/{uuid}");
        String path = uriBuilder.buildAndExpand(parametersUuid).toUriString();

        var requestSpec = restClient.put().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (parameters != null) {
            requestSpec.body(parameters);
        }
        requestSpec.retrieve().toBodilessEntity();
    }

    public void resetSecurityAnalysisParameters(UUID parametersUuid) {
        var uriBuilder = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters/{uuid}/reset");
        String path = uriBuilder.buildAndExpand(parametersUuid).toUriString();
        restClient.put().uri(baseUri + path).retrieve().toBodilessEntity();
    }

    @Override
    public UUID duplicateParameters(UUID sourceParametersUuid) {
        Objects.requireNonNull(sourceParametersUuid);
        return callWithOptionalServerAndDefaultValue(() -> {
            var path = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + DELIMITER + PATH_PARAM_PARAMETERS + DELIMITER + "{uuid}" + DELIMITER + "duplicate")
                    .buildAndExpand(sourceParametersUuid).toUriString();

            return restClient.post().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON)

            .retrieve().body(UUID.class);
        });
    }

    public String getSecurityAnalysisParameters(UUID parametersUuid) {
        Objects.requireNonNull(parametersUuid);

        String path = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + PARAMETERS_URI)
                .buildAndExpand(parametersUuid).toUriString();

        return restClient.get().uri(baseUri + path)
            .retrieve().body(String.class);
    }

    public UUID getSecurityAnalysisParametersUuidOrElseCreateDefaults(StudyEntity studyEntity) {
        if (studyEntity.getSecurityAnalysisParametersUuid() == null) {
            studyEntity.setSecurityAnalysisParametersUuid(createDefaultParameters());

        }
        return studyEntity.getSecurityAnalysisParametersUuid();
    }

    @Override
    public void deleteParameters(UUID uuid) {
        Objects.requireNonNull(uuid);
        callWithOptionalServer(() -> {
            String path = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + PARAMETERS_URI)
                    .buildAndExpand(uuid)
                    .toUriString();

            restClient.delete().uri(baseUri + path)
            .retrieve().toBodilessEntity();
        });
    }

    @Override
    public UUID createDefaultParameters() {
        return callWithOptionalServerAndDefaultValue(() -> {
            var path = UriComponentsBuilder
                    .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters/default")
                    .buildAndExpand()
                    .toUriString();

            return restClient.post().uri(baseUri + path)
            .retrieve().body(UUID.class);
        });
    }

    public UUID createSecurityAnalysisParameters(String parameters) {
        var path = UriComponentsBuilder
                .fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters")
                .buildAndExpand()
                .toUriString();

        var requestSpec = restClient.post().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (parameters != null) {
            requestSpec.body(parameters);
        }
        return requestSpec.retrieve().body(UUID.class);
    }

    @Override
    public List<String> getEnumValues(String enumName, UUID resultUuid) {
        return getEnumValues(enumName, resultUuid, SECURITY_ANALYSIS_API_VERSION, restClient);
    }

    public String getProviders() {
        return restClient.get().uri(getBaseUri() + DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/providers")
            .retrieve().body(String.class);
    }

    public String getDefaultLimitReductions() {
        return restClient.get().uri(getBaseUri() + DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters/default-limit-reductions")
            .retrieve().body(String.class);
    }

    public String getParameters(UUID parameterUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters/{parameterUuid}").buildAndExpand(parameterUuid).toUriString();
        return restClient.get().uri(getBaseUri() + path)
            .retrieve().body(String.class);
    }

    public void updateParameters(UUID parameterUuid, @Nullable String parameters) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + SECURITY_ANALYSIS_API_VERSION + "/parameters/{parameterUuid}").buildAndExpand(parameterUuid).toUriString();
        var requestSpec = restClient.put().uri(getBaseUri() + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (parameters != null) {
            requestSpec.body(parameters);
        }
        requestSpec.retrieve().toBodilessEntity();
    }
}
