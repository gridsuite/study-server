/**
 * Copyright (c) 2022, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.service;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;
import org.gridsuite.study.server.dto.CompressionType;
import org.gridsuite.study.server.dto.RootNetworkInfos;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.caseimport.CaseImportReceiver;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import org.gridsuite.study.server.dto.networkexport.NetworkExportReceiver;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.gridsuite.study.server.error.StudyException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.CASE_FORMAT;
import static org.gridsuite.study.server.StudyConstants.CASE_UUID;
import static org.gridsuite.study.server.StudyConstants.DELIMITER;
import static org.gridsuite.study.server.StudyConstants.HEADER_USER_ID;
import static org.gridsuite.study.server.StudyConstants.NETWORK_CONVERSION_API_VERSION;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_EXPORT_INFOS;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_RECEIVER;
import static org.gridsuite.study.server.StudyConstants.QUERY_PARAM_VARIANT_ID;
import static org.gridsuite.study.server.StudyConstants.REPORT_UUID;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NETWORK_EXPORT_FAILED;

@Service
public class NetworkConversionService {

    private final RestClient restClient;

    @Setter
    @Getter
    private String networkConversionServerBaseUri;

    private final ObjectMapper objectMapper;

    public NetworkConversionService(@Value("${powsybl.services.network-conversion-server.base-uri:http://network-conversion-server/}") String networkConversionServerBaseUri,
            ObjectMapper objectMapper,
            RestClient restClient) {
        this.networkConversionServerBaseUri = networkConversionServerBaseUri;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    /**
     * if *variantId* is not null, 2 variant will be created from network-conversion-server
     * - one variant for root node - INITIAL_VARIANT
     * - one variant cloned from the previous one for the 1st node - *variantId*
     */
    public void persistNetwork(RootNetworkInfos rootNetworkInfos, UUID studyUuid, String variantId, String userId, UUID importReportUuid, Map<String, Object> importParameters,
            CaseImportAction caseImportAction) {
        persistNetwork(rootNetworkInfos, studyUuid, variantId, userId, importReportUuid, importParameters, caseImportAction, null, null);
    }

    public void persistNetwork(RootNetworkInfos rootNetworkInfos, UUID studyUuid, String variantId, String userId, UUID importReportUuid,
                               Map<String, Object> importParameters, CaseImportAction caseImportAction,
                               UUID loadflowParametersUuid, List<ModificationInfo> modificationInfos) {
        String receiver;
        try {
            receiver = URLEncoder.encode(objectMapper.writeValueAsString(
                        new CaseImportReceiver(studyUuid, rootNetworkInfos.getId(), rootNetworkInfos.getCaseInfos().getCaseUuid(), rootNetworkInfos.getCaseInfos().getOriginalCaseUuid(),
                                importReportUuid, userId, System.nanoTime(), caseImportAction, loadflowParametersUuid, modificationInfos
                    )), StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }

        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks")
            .queryParam(CASE_UUID, rootNetworkInfos.getCaseInfos().getCaseUuid())
            .queryParamIfPresent(QUERY_PARAM_VARIANT_ID, Optional.ofNullable(variantId))
            .queryParam(REPORT_UUID, importReportUuid)
            .queryParam(QUERY_PARAM_RECEIVER, receiver)
            .queryParam(CASE_FORMAT, rootNetworkInfos.getCaseInfos().getCaseFormat());

        String path = builder
                .buildAndExpand()
                .toUriString();

        var requestSpec = restClient.post().uri(getNetworkConversionServerBaseUri() + path)
            .contentType(MediaType.APPLICATION_JSON);
        if (importParameters != null) {
            requestSpec.body(importParameters);
        }
        requestSpec.retrieve().toBodilessEntity();
    }

    public String getExportFormats() {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/export/formats")
            .toUriString();

        ParameterizedTypeReference<String> typeRef = new ParameterizedTypeReference<>() {
        };

        return restClient.get().uri(getNetworkConversionServerBaseUri() + path)
            .retrieve().body(typeRef);
    }

    public UUID exportNetwork(UUID networkUuid, UUID studyUuid, String variantId, NodeExportInfos exportInfos, String format, CompressionType compression, String userId, String parametersJson) {

        try {
            var uriComponentsBuilder = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION
                + "/networks/{networkUuid}/export/{format}");

            if (compression != null) {
                uriComponentsBuilder.queryParam("compression", compression);
            }
            if (!StringUtils.isEmpty(variantId)) {
                uriComponentsBuilder.queryParam("variantId", variantId);
            }

            if (!StringUtils.isEmpty(exportInfos.fileName())) {
                uriComponentsBuilder.queryParam("fileName", exportInfos.fileName());
            }
            String receiver = URLEncoder.encode(objectMapper.writeValueAsString(new NetworkExportReceiver(studyUuid, userId)), StandardCharsets.UTF_8);
            uriComponentsBuilder.queryParam(QUERY_PARAM_RECEIVER, receiver);

            String exportInfosStr = URLEncoder.encode(objectMapper.writeValueAsString(exportInfos), StandardCharsets.UTF_8);
            uriComponentsBuilder.queryParam(QUERY_PARAM_EXPORT_INFOS, exportInfosStr);

            String path = uriComponentsBuilder.buildAndExpand(networkUuid, format).toUriString();

            var requestSpec = restClient.post().uri(getNetworkConversionServerBaseUri() + path)
                .contentType(MediaType.APPLICATION_JSON);
            if (parametersJson != null) {
                requestSpec.body(parametersJson);
            }
            return requestSpec.retrieve().body(UUID.class);
        } catch (Exception e) {
            throw new StudyException(NETWORK_EXPORT_FAILED, e.getMessage());
        }
    }

    public ResponseEntity<Resource> downloadExportedNetworkFile(UUID exportUuid, String userId) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/download-file/{exportUuid}")
                .buildAndExpand(exportUuid)
                .toUriString();

        return restClient.get().uri(getNetworkConversionServerBaseUri() + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .retrieve().toEntity(Resource.class);
    }

    public void reindexStudyNetworkEquipments(UUID networkUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks/{networkUuid}/reindex-all")
            .buildAndExpand(networkUuid)
            .toUriString();
        restClient.post().uri(getNetworkConversionServerBaseUri() + path)
            .retrieve().toBodilessEntity();
    }

    public boolean checkStudyIndexationStatus(UUID networkUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/networks/{networkUuid}/indexed-equipments")
            .buildAndExpand(networkUuid)
            .toUriString();

        ParameterizedTypeReference<String> typeRef = new ParameterizedTypeReference<>() {
        };
        return restClient.head().uri(getNetworkConversionServerBaseUri() + path)
            .retrieve().toEntity(typeRef).getStatusCode() == HttpStatus.OK;
    }

    public String getCaseImportParameters(UUID caseUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + NETWORK_CONVERSION_API_VERSION + "/cases/{caseUuid}/import-parameters")
            .buildAndExpand(caseUuid).toUriString();
        return restClient.get().uri(getNetworkConversionServerBaseUri() + path)
            .retrieve().body(String.class);
    }

}
