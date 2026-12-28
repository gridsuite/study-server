/*
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.service.dynamicsecurityanalysis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.gridsuite.study.server.dto.NodeReceiver;
import org.gridsuite.study.server.dto.ReportInfos;
import org.gridsuite.study.server.dto.dynamicsecurityanalysis.DynamicSecurityAnalysisStatus;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.service.RemoteServicesInspector;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.common.AbstractComputationRestService;
import org.gridsuite.study.server.service.common.ComputationParameters;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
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
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_RECEIVER;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_REPORTER_ID;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_REPORT_TYPE;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_REPORT_UUID;
import static org.gridsuite.study.server.notification.NotificationService.HEADER_USER_ID;
import static org.gridsuite.study.server.service.client.RemoteServiceName.DYNAMIC_SECURITY_ANALYSIS_SERVER;
import static org.gridsuite.study.server.service.client.util.UrlUtil.buildEndPointUrl;

/**
 * @author Thang PHAM <quyet-thang.pham at rte-france.com>
 */
@Service
public class DynamicSecurityAnalysisRestService extends AbstractComputationRestService implements ComputationParameters {

    public static final String API_VERSION = DYNAMIC_SECURITY_ANALYSIS_API_VERSION;
    public static final String DYNAMIC_SECURITY_ANALYSIS_END_POINT_PARAMETER = "parameters";
    public static final String DYNAMIC_SECURITY_ANALYSIS_END_POINT_RUN = "networks";
    public static final String DYNAMIC_SECURITY_ANALYSIS_END_POINT_RESULT = "results";

    private final ObjectMapper objectMapper;

    public DynamicSecurityAnalysisRestService(
            @Value("${gridsuite.services.dynamic-security-analysis-server.base-uri:http://dynamic-security-analysis-server/}") String dynamicSecurityAnalysisServerBaseUri,
            RemoteServicesInspector remoteServicesInspector, RestClient restClient, ObjectMapper objectMapper) {
        super(dynamicSecurityAnalysisServerBaseUri, restClient, remoteServicesInspector, DYNAMIC_SECURITY_ANALYSIS_SERVER);
        this.objectMapper = objectMapper;
    }

    public String getParameters(UUID parametersUuid) {
        Objects.requireNonNull(parametersUuid);

        String url = getParametersWithUuidUrl(parametersUuid);

        return getRestClient().get().uri(url)
            .retrieve().body(String.class);
    }

    private String getParametersWithUuidUrl(UUID parametersUuid) {
        String parametersBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_PARAMETER);

        return UriComponentsBuilder.fromUriString(parametersBaseUrl + "/{uuid}")
                .buildAndExpand(parametersUuid)
                .toUriString();
    }

    public String getProviders() {
        String url = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, "providers");
        return getRestClient().get().uri(url)
            .retrieve().body(String.class);
    }

    public ResponseEntity<Resource> downloadDebugFile(UUID resultUuid) {
        String resultBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_RESULT);
        String url = UriComponentsBuilder.fromUriString(resultBaseUrl + "/{resultUuid}/download-debug-file")
                .buildAndExpand(resultUuid)
                .toUriString();
        return getRestClient().get().uri(url)
            .retrieve().toEntity(Resource.class);
    }

    public UUID createParameters(String parameters) {
        Objects.requireNonNull(parameters);

        String parametersBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_PARAMETER);

        String url = UriComponentsBuilder.fromUriString(parametersBaseUrl)
                .buildAndExpand()
                .toUriString();

        return getRestClient().post().uri(url)
            .contentType(MediaType.APPLICATION_JSON)
            .body(parameters)
            .retrieve().body(UUID.class);
    }

    public UUID createDefaultParameters() {
        return callWithOptionalServerAndDefaultValue(() -> {
            String parametersBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_PARAMETER);

            String url = UriComponentsBuilder.fromUriString(parametersBaseUrl + "/default")
                    .buildAndExpand()
                    .toUriString();

            return getRestClient().post().uri(url)
            .retrieve().body(UUID.class);
        });
    }

    public void updateParameters(UUID parametersUuid, String parametersInfos) {
        Objects.requireNonNull(parametersUuid);
        Objects.requireNonNull(parametersInfos);

        String url = getParametersWithUuidUrl(parametersUuid);

        getRestClient().put().uri(url)
            .contentType(MediaType.APPLICATION_JSON)
            .body(parametersInfos)
            .retrieve().toBodilessEntity();
    }

    public void resetParameters(UUID parametersUuid) {
        Objects.requireNonNull(parametersUuid);

        String url = getParametersWithUuidUrl(parametersUuid) + "/reset";

        getRestClient().put().uri(url).retrieve().toBodilessEntity();
    }

    public UUID duplicateParameters(UUID sourceParameterId) {
        Objects.requireNonNull(sourceParameterId);
        return callWithOptionalServerAndDefaultValue(() -> {
            String parametersBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_PARAMETER);

            String url = UriComponentsBuilder.fromUriString(parametersBaseUrl + "/{uuid}/duplicate")
                    .buildAndExpand(sourceParameterId)
                    .toUriString();

            return getRestClient().post().uri(url)
            .retrieve().body(UUID.class);
        });
    }

    public void deleteParameters(UUID parametersUuid) {
        Objects.requireNonNull(parametersUuid);
        callWithOptionalServer(() -> {
            String url = getParametersWithUuidUrl(parametersUuid);

            // call dynamic-security-analysis REST API
            getRestClient().delete().uri(url)
            .retrieve().toBodilessEntity();
        });
    }

    public UUID runDynamicSecurityAnalysis(UUID nodeUuid, UUID rootNetworkUuid, UUID networkUuid,
        String variantId, UUID reportUuid, UUID dynamicSimulationResultUuid, UUID parametersUuid, String userId, boolean debug) {

        // create receiver for getting back the notification in rabbitmq
        String receiver;

        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NodeReceiver(nodeUuid, rootNetworkUuid)),
                    StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        ReportInfos reportInfos = new ReportInfos(reportUuid, nodeUuid);
        Objects.requireNonNull(receiver);
        Objects.requireNonNull(networkUuid);
        Objects.requireNonNull(reportInfos);
        Objects.requireNonNull(dynamicSimulationResultUuid);
        Objects.requireNonNull(parametersUuid);

        String runBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_RUN);

        UriComponentsBuilder uriComponentsBuilder = UriComponentsBuilder.fromUriString(runBaseUrl + "/{networkUuid}/run");
        if (StringUtils.isNotBlank(variantId)) {
            uriComponentsBuilder.queryParam(QUERY_PARAM_VARIANT_ID, variantId);
        }
        if (debug) {
            uriComponentsBuilder.queryParam(QUERY_PARAM_DEBUG, true);
        }
        uriComponentsBuilder
                .queryParam("dynamicSimulationResultUuid", dynamicSimulationResultUuid)
                .queryParam("parametersUuid", parametersUuid)
                .queryParam(QUERY_PARAM_RECEIVER, receiver)
                .queryParam(QUERY_PARAM_REPORT_UUID, reportInfos.reportUuid())
                .queryParam(QUERY_PARAM_REPORTER_ID, reportInfos.nodeUuid())
                .queryParam(QUERY_PARAM_REPORT_TYPE, StudyService.ReportType.DYNAMIC_SECURITY_ANALYSIS.reportKey);
        String url = uriComponentsBuilder
                .buildAndExpand(networkUuid)
                .toUriString();

        // call dynamic-security-analysis REST API

        return getRestClient().post().uri(url)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .retrieve().body(UUID.class);
    }

    public DynamicSecurityAnalysisStatus getStatus(UUID resultUuid) {
        if (resultUuid == null) {
            return null;
        }
        Objects.requireNonNull(resultUuid);

        String resultBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_RESULT);

        String url = UriComponentsBuilder.fromUriString(resultBaseUrl + "/{resultUuid}/status")
                .buildAndExpand(resultUuid)
                .toUriString();

        // call dynamic-security-analysis REST API
        return getRestClient().get().uri(url)
            .retrieve().body(DynamicSecurityAnalysisStatus.class);
    }

    public void invalidateStatus(List<UUID> resultUuids) {
        if (CollectionUtils.isEmpty(resultUuids)) {
            return;
        }

        String resultBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_RESULT);

        String url = UriComponentsBuilder.fromUriString(resultBaseUrl + "/invalidate-status")
                .queryParam("resultUuid", resultUuids)
                .build()
                .toUriString();
        getRestClient().put().uri(url)
            .retrieve().toBodilessEntity();
    }

    public void deleteResults(List<UUID> resultUuids) {
        if (Objects.requireNonNull(resultUuids, "resultUuids must not be null").isEmpty()) {
            return;
        }
        String resultBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_RESULT);
        UriComponentsBuilder uriComponentsBuilder = UriComponentsBuilder.fromUriString(resultBaseUrl).queryParam(QUERY_PARAM_RESULTS_UUIDS, resultUuids);
        String path = uriComponentsBuilder.build().toUriString();
        // call dynamic-security-analysis REST API
        getRestClient().delete().uri(path)
            .retrieve().toBodilessEntity();
    }

    public Integer getResultsCount() {
        String resultBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_RESULT);
        String url = UriComponentsBuilder.fromUriString(resultBaseUrl)
                .toUriString();

        // call dynamic-security-analysis REST API
        return getRestClient().get().uri(url)
            .retrieve().body(Integer.class);
    }

    public void deleteAllResults() {
        deleteAllRemoteResults(DELIMITER + DYNAMIC_SECURITY_ANALYSIS_API_VERSION + "/supervision/results");
    }

    public UUID getDynamicSecurityAnalysisParametersUuidOrElseCreateDefault(StudyEntity studyEntity) {
        if (studyEntity.getDynamicSecurityAnalysisParametersUuid() == null) {
            // not supposed to happen because we create it as the study creation
            studyEntity.setDynamicSecurityAnalysisParametersUuid(createDefaultParameters());
        }
        return studyEntity.getDynamicSecurityAnalysisParametersUuid();
    }

    public String getProvider(UUID parametersUuid) {
        Objects.requireNonNull(parametersUuid);
        String parametersBaseUrl = buildEndPointUrl(getBaseUri(), DYNAMIC_SECURITY_ANALYSIS_API_VERSION, DYNAMIC_SECURITY_ANALYSIS_END_POINT_PARAMETER);

        String url = UriComponentsBuilder.fromUriString(parametersBaseUrl + "/{uuid}/provider")
                .buildAndExpand(parametersUuid)
                .toUriString();

        return getRestClient().get().uri(url)
            .retrieve().body(String.class);
    }

    @Override
    public List<String> getEnumValues(String enumName, UUID resultUuidOpt) {
        return List.of();
    }
}
