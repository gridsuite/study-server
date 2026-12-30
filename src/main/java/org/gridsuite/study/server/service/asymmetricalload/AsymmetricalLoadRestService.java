/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.asymmetricalload;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.gridsuite.study.server.dto.NodeReceiver;
import org.gridsuite.study.server.dto.PccMinStatus;
import org.gridsuite.study.server.dto.ReportInfos;
import org.gridsuite.study.server.dto.RunAsymmetricalLoadParametersInfos;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.service.RemoteServicesInspector;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.common.AbstractComputationRestService;
import org.gridsuite.study.server.service.common.ComputationParameters;
import org.gridsuite.study.server.utils.ResultParameters;
import org.gridsuite.study.server.utils.StudyUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.*;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.COMPUTATION_RUNNING;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;
import static org.gridsuite.study.server.service.client.RemoteServiceName.*;

/**
 * @author Etienne Lesot <etienne.lesot at rte-france.com>
 */
@Service
public class AsymmetricalLoadRestService extends AbstractComputationRestService implements ComputationParameters {
    static final String RESULT_UUID = "resultUuid";
    static final String RESULTS = "results";
    static final String BUS_ID = "busId";
    private static final String PARAMETER_UUID = "{parametersUuid}";
    private static final String ASYMMETRICAL_LOAD = "asymmetrical-load";
    private static final String ASYMMETRICAL_LOAD_URI = DELIMITER + PCC_MIN_API_VERSION + DELIMITER + ASYMMETRICAL_LOAD;
    private static final String ASYMMETRICAL_LOAD_PARAMETERS_URI = ASYMMETRICAL_LOAD_URI + DELIMITER + PATH_PARAM_PARAMETERS;
    private static final String ASYMMETRICAL_LOAD_PARAMETER_URI = ASYMMETRICAL_LOAD_PARAMETERS_URI + DELIMITER + PARAMETER_UUID;

    private final ObjectMapper objectMapper;

    @Autowired
    public AsymmetricalLoadRestService(@Value("${gridsuite.services.pcc-min-server.base-uri:http://pcc-min-server/}") String pccMinServerBaseUri,
                                       RemoteServicesInspector remoteServicesInspector,
                                       ObjectMapper objectMapper, RestClient restClient) {
        super(pccMinServerBaseUri, restClient, remoteServicesInspector, PCC_MIN_SERVER);
        this.objectMapper = objectMapper;
    }

    public UUID runAsymmetricalLoad(UUID networkUuid, String variantId, RunAsymmetricalLoadParametersInfos parametersInfos, ReportInfos reportInfos, String receiver, String userId) {
        var uriComponentsBuilder = UriComponentsBuilder
            .fromPath(ASYMMETRICAL_LOAD_URI + DELIMITER + "networks/{networkUuid}/run-and-save")
            .queryParam(QUERY_PARAM_REPORT_UUID, reportInfos.reportUuid().toString())
            .queryParam(QUERY_PARAM_REPORTER_ID, reportInfos.nodeUuid())
            .queryParam(QUERY_PARAM_REPORT_TYPE, StudyService.ReportType.ASYMMETRICAL_LOAD.reportKey);

        if (parametersInfos.getShortCircuitParametersUuid() != null) {
            uriComponentsBuilder.queryParam(QUERY_PARAM_SHORT_CIRCUIT_UUID, parametersInfos.getShortCircuitParametersUuid());
        }
        if (parametersInfos.getAsymmetricalLoadParametersUuid() != null) {
            uriComponentsBuilder.queryParam(QUERY_PARAM_ASYMMETRICAL_LOAD_UUID, parametersInfos.getAsymmetricalLoadParametersUuid());
        }
        if (!StringUtils.isBlank(variantId)) {
            uriComponentsBuilder.queryParam(QUERY_PARAM_VARIANT_ID, variantId);
        }
        if (!StringUtils.isBlank(parametersInfos.getBusId())) {
            uriComponentsBuilder.queryParam(BUS_ID, parametersInfos.getBusId());
        }
        var path = uriComponentsBuilder.queryParam(QUERY_PARAM_RECEIVER, receiver).buildAndExpand(networkUuid).toUriString();

        return restClient.post().uri(baseUri + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .retrieve().body(UUID.class);
    }

    public void stopAsymmetricalLoad(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, UUID resultUuid) {
        Objects.requireNonNull(studyUuid);
        Objects.requireNonNull(nodeUuid);

        if (resultUuid == null) {
            return;
        }

        String receiver;
        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NodeReceiver(nodeUuid, rootNetworkUuid)), StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        String path = UriComponentsBuilder
            .fromPath(ASYMMETRICAL_LOAD_URI + DELIMITER + "results/{resultUuid}/stop")
            .queryParam(QUERY_PARAM_RECEIVER, receiver).buildAndExpand(resultUuid).toUriString();

        restClient.put().uri(baseUri + path)
            .retrieve().toBodilessEntity();
    }

    public String getAsymmetricalLoadStatus(UUID resultUuid) {
        if (resultUuid == null) {
            return null;
        }
        String path = UriComponentsBuilder
            .fromPath(ASYMMETRICAL_LOAD_URI + DELIMITER + "results/{resultUuid}/status")
            .buildAndExpand(resultUuid).toUriString();
        return restClient.get().uri(baseUri + path)
            .retrieve().body(String.class);
    }

    public void deleteResults(List<UUID> resultsUuids) {
        deleteCalculationResults(resultsUuids, ASYMMETRICAL_LOAD_URI + "/results", restClient, baseUri);
    }

    public Integer getAsymmetricalLoadResultsCount() {
        String path = UriComponentsBuilder
            .fromPath(DELIMITER + PCC_MIN_API_VERSION + DELIMITER + "supervision/asymmetrical-load/results-count").toUriString();
        return restClient.get().uri(baseUri + path)
            .retrieve().body(Integer.class);
    }

    public void deleteAllResults() {
        deleteAllRemoteResults(DELIMITER + PCC_MIN_API_VERSION + "/supervision/asymmetrical-load/results");
    }

    public void assertAsymmetricalLoadNotRunning(UUID resultUuid) {
        String status = getAsymmetricalLoadStatus(resultUuid);
        if (PccMinStatus.RUNNING.name().equals(status)) {
            throw new StudyException(COMPUTATION_RUNNING);
        }
    }

    public void invalidateAsymmetricalLoadStatus(List<UUID> uuids) {
        if (!uuids.isEmpty()) {
            String path = UriComponentsBuilder
                .fromPath(ASYMMETRICAL_LOAD_URI + DELIMITER + "results/invalidate-status")
                .queryParam(RESULT_UUID, uuids).build().toUriString();

            restClient.put().uri(baseUri + path)
                .retrieve().toBodilessEntity();
        }
    }

    @Override
    public List<String> getEnumValues(String enumName, UUID resultUuidOpt) {
        return List.of();
    }

    private String getAsymmetricalLoadResultsPageResourcePath(UUID resultUuid) {
        if (resultUuid == null) {
            return null;
        }
        return UriComponentsBuilder.fromPath(ASYMMETRICAL_LOAD_URI + DELIMITER + "results" + "/{resultUuid}").buildAndExpand(resultUuid).toUriString();
    }

    public String getAsymmetricalLoadResultsPage(ResultParameters resultParameters, String filters, String globalFilters, Pageable pageable) {
        String resultsPath = getAsymmetricalLoadResultsPageResourcePath(resultParameters.getResultUuid());
        if (resultsPath == null) {
            return null;
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(baseUri + resultsPath);
        if (filters != null && !filters.isEmpty()) {
            builder.queryParam(QUERY_PARAM_FILTERS, filters);
        }
        if (globalFilters != null && !globalFilters.isEmpty()) {
            builder.queryParam(QUERY_PARAM_GLOBAL_FILTERS, URLEncoder.encode(globalFilters, StandardCharsets.UTF_8));
            builder.queryParam(QUERY_PARAM_NETWORK_UUID, resultParameters.getNetworkUuid());
            if (!StringUtils.isBlank(resultParameters.getVariantId())) {
                builder.queryParam(QUERY_PARAM_VARIANT_ID, resultParameters.getVariantId());
            }
        }
        StudyUtils.addPageableToQueryParams(builder, pageable);
        return restClient.get().uri(builder.build().encode().toUri())
            .retrieve().body(String.class);
    }

    public UUID createAsymmetricalLoadParameters(String parameters) {
        var path = UriComponentsBuilder
            .fromPath(ASYMMETRICAL_LOAD_PARAMETERS_URI)
            .buildAndExpand()
            .toUriString();

        var requestSpec = restClient.post().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (parameters != null) {
            requestSpec.body(parameters);
        }
        return requestSpec.retrieve().body(UUID.class);
    }

    public void updateAsymmetricalLoadParameters(UUID parametersUuid, String parameters) {
        var uriBuilder = UriComponentsBuilder.fromPath(ASYMMETRICAL_LOAD_PARAMETER_URI);
        String path = uriBuilder.buildAndExpand(parametersUuid).toUriString();

        var requestSpec = restClient.put().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (parameters != null) {
            requestSpec.body(parameters);
        }
        requestSpec.retrieve().toBodilessEntity();
    }

    public void resetAsymmetricalLoadParameters(UUID parametersUuid) {
        var uriBuilder = UriComponentsBuilder.fromPath(ASYMMETRICAL_LOAD_PARAMETER_URI);
        String path = uriBuilder.buildAndExpand(parametersUuid).toUriString();
        restClient.put().uri(baseUri + path).retrieve().toBodilessEntity();
    }

    public UUID getAsymmetricalLoadParametersUuidOrElseCreateDefaults(StudyEntity studyEntity) {
        if (studyEntity.getAsymmetricalLoadParametersUuid() == null) {
            studyEntity.setAsymmetricalLoadParametersUuid(createDefaultParameters());
        }
        return studyEntity.getAsymmetricalLoadParametersUuid();
    }

    @Override
    public UUID createDefaultParameters() {
        return callWithOptionalServerAndDefaultValue(() -> {
            var path = UriComponentsBuilder
                    .fromPath(ASYMMETRICAL_LOAD_PARAMETERS_URI + DELIMITER + "default")
                    .buildAndExpand()
                    .toUriString();

            return restClient.post().uri(baseUri + path)
                .retrieve().body(UUID.class);
        });
    }

    public String getAsymmetricalLoadParameters(UUID parametersUuid) {
        Objects.requireNonNull(parametersUuid);

        String path = UriComponentsBuilder.fromPath(ASYMMETRICAL_LOAD_PARAMETER_URI)
            .buildAndExpand(parametersUuid).toUriString();

        return restClient.get().uri(baseUri + path)
            .retrieve().body(String.class);
    }

    @Override
    public void deleteParameters(UUID uuid) {
        Objects.requireNonNull(uuid);
        callWithOptionalServer(() -> {
            String path = UriComponentsBuilder
                .fromPath(ASYMMETRICAL_LOAD_PARAMETER_URI)
                .buildAndExpand(uuid)
                .toUriString();

            restClient.delete().uri(baseUri + path)
                .retrieve().toBodilessEntity();
        });
    }

    @Override
    public UUID duplicateParameters(UUID sourceParametersUuid) {
        Objects.requireNonNull(sourceParametersUuid);
        return callWithOptionalServerAndDefaultValue(() -> {
            String path = UriComponentsBuilder
                    .fromPath(ASYMMETRICAL_LOAD_PARAMETERS_URI + "/{uuid}/duplicate")
                    .buildAndExpand(sourceParametersUuid)
                    .toUriString();

            return restClient.post().uri(baseUri + path)
            .contentType(MediaType.APPLICATION_JSON)
            .retrieve().body(UUID.class);
        });
    }

    public ResponseEntity<byte[]> exportAsymmetricalLoadResultsAsCsv(UUID resultUuid, String csvHeaders, UUID networkUuid, String variantId, Sort sort, String filters, String globalFilters) {
        Objects.requireNonNull(csvHeaders);
        if (resultUuid == null) {
            throw new StudyException(NOT_FOUND, "Result of asymmetrical load was not found");
        }

        UriComponentsBuilder uriBuilder = UriComponentsBuilder.fromUriString(baseUri)
            .pathSegment(PCC_MIN_API_VERSION, ASYMMETRICAL_LOAD, RESULTS, resultUuid.toString(), "csv");

        if (StringUtils.isNotBlank(filters)) {
            uriBuilder.queryParam(QUERY_PARAM_FILTERS, URLEncoder.encode(filters, StandardCharsets.UTF_8));
        }
        if (!StringUtils.isEmpty(globalFilters)) {
            uriBuilder.queryParam(QUERY_PARAM_GLOBAL_FILTERS, URLEncoder.encode(globalFilters, StandardCharsets.UTF_8));
            uriBuilder.queryParam(QUERY_PARAM_NETWORK_UUID, networkUuid);
            if (!StringUtils.isBlank(variantId)) {
                uriBuilder.queryParam(QUERY_PARAM_VARIANT_ID, variantId);
            }
        }
        for (Sort.Order order : sort) {
            uriBuilder.queryParam("sort", order.getProperty() + "," + order.getDirection());
        }
        URI uri = uriBuilder.build().encode().toUri();

        return restClient.post().uri(uri)
            .contentType(MediaType.APPLICATION_JSON)
            .body(csvHeaders)
            .retrieve().toEntity(byte[].class);
    }
}
