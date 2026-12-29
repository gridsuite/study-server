/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.study.server.dto.CompressionType;
import org.gridsuite.study.server.dto.RootNetworkInfos;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.caseimport.CaseImportReceiver;
import org.gridsuite.study.server.dto.networkexport.NetworkExportReceiver;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.*;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class NetworkConversionRestService {
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private String baseUri;

    public NetworkConversionRestService(@Value("${powsybl.services.network-conversion-server.base-uri:http://network-conversion-server/}") String baseUri,
                                        ObjectMapper objectMapper, RestClient restClient) {
        this.baseUri = baseUri;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    public void setBaseUri(String baseUri) {
        this.baseUri = baseUri;
    }

    public void persistNetwork(RootNetworkInfos infos, UUID studyUuid, String variantId, String userId, UUID reportUuid,
                               Map<String, Object> parameters, CaseImportAction action) throws JsonProcessingException {
        String receiver = URLEncoder.encode(objectMapper.writeValueAsString(new CaseImportReceiver(studyUuid, infos.getId(),
                infos.getCaseInfos().getCaseUuid(), infos.getCaseInfos().getOriginalCaseUuid(), reportUuid, userId,
                System.nanoTime(), action)), StandardCharsets.UTF_8);
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks")
                .queryParam(CASE_UUID, infos.getCaseInfos().getCaseUuid()).queryParamIfPresent(QUERY_PARAM_VARIANT_ID, Optional.ofNullable(variantId))
                .queryParam(REPORT_UUID, reportUuid).queryParam(QUERY_PARAM_RECEIVER, receiver)
                .queryParam(CASE_FORMAT, infos.getCaseInfos().getCaseFormat()).build().toUriString();
        var request = restClient.post().uri(baseUri + path).contentType(MediaType.APPLICATION_JSON);
        if (parameters != null) {
            request.body(parameters);
        }
        request.retrieve().toBodilessEntity();
    }

    public String getExportFormats() {
        return restClient.get().uri(baseUri + DELIMITER + NETWORK_CONVERSION_API_VERSION + "/export/formats")
                .retrieve().body(new ParameterizedTypeReference<String>() { });
    }

    public UUID exportNetwork(UUID networkUuid, UUID studyUuid, String variantId, NodeExportInfos infos, String format,
                              CompressionType compression, String userId, String parametersJson) throws JsonProcessingException {
        var builder = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks/{networkUuid}/export/{format}");
        if (compression != null) {
            builder.queryParam("compression", compression);
        }
        if (variantId != null && !variantId.isEmpty()) {
            builder.queryParam("variantId", variantId);
        }
        if (infos.fileName() != null && !infos.fileName().isEmpty()) {
            builder.queryParam("fileName", infos.fileName());
        }
        builder.queryParam(QUERY_PARAM_RECEIVER, URLEncoder.encode(objectMapper.writeValueAsString(new NetworkExportReceiver(studyUuid, userId)), StandardCharsets.UTF_8));
        builder.queryParam(QUERY_PARAM_EXPORT_INFOS, URLEncoder.encode(objectMapper.writeValueAsString(infos), StandardCharsets.UTF_8));
        var request = restClient.post().uri(baseUri + builder.buildAndExpand(networkUuid, format).toUriString()).contentType(MediaType.APPLICATION_JSON);
        if (parametersJson != null) {
            request.body(parametersJson);
        }
        return request.retrieve().body(UUID.class);
    }

    public ResponseEntity<Resource> download(UUID exportUuid, String userId) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/download-file/{exportUuid}").buildAndExpand(exportUuid).toUriString();
        return restClient.get().uri(baseUri + path).headers(h -> h.set(HEADER_USER_ID, userId)).retrieve().toEntity(Resource.class);
    }

    public void reindex(UUID networkUuid) {
        String path = DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks/" + networkUuid + "/reindex-all";
        restClient.post().uri(baseUri + path).retrieve().toBodilessEntity();
    }

    public boolean isIndexed(UUID networkUuid) {
        String path = DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks/" + networkUuid + "/indexed-equipments";
        return restClient.head().uri(baseUri + path).retrieve().toBodilessEntity().getStatusCode() == HttpStatus.OK;
    }

    public String getCaseImportParameters(UUID caseUuid) {
        String path = DELIMITER + NETWORK_CONVERSION_API_VERSION + "/cases/" + caseUuid + "/import-parameters";
        return restClient.get().uri(baseUri + path).retrieve().body(String.class);
    }
}
