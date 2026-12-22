/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Objects;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.DYNAMIC_MAPPING_API_VERSION;
import static org.gridsuite.study.server.service.client.util.UrlUtil.buildEndPointUrl;

/**
 * @author Thang PHAM <quyet-thang.pham at rte-france.com>
 */
@Service
public class DynamicMappingService {
    public static final String API_VERSION = DYNAMIC_MAPPING_API_VERSION;
    public static final String DYNAMIC_MAPPING_END_POINT_NETWORK = "/network";
    public static final String NETWORK_MATCHES_URI = "/{networkUuid}/matches/rule";
    public static final String NETWORK_VALUES_URI = "/{networkUuid}/values";
    private final RestClient restClient;
    private String dynamicMappingServerBaseUri;

    public DynamicMappingService(@Value("${gridsuite.services.dynamic-mapping-server.base-uri:http://dynamic-mapping-server/}") String dynamicMappingServerBaseUri, RestClient restClient) {
        this.dynamicMappingServerBaseUri = dynamicMappingServerBaseUri;
        this.restClient = restClient;
    }

    public String getNetworkValues(UUID networkUuid) {
        String networkBasePath = buildEndPointUrl(dynamicMappingServerBaseUri, API_VERSION, DYNAMIC_MAPPING_END_POINT_NETWORK);
        String url = UriComponentsBuilder.fromUriString(networkBasePath + NETWORK_VALUES_URI)
                .buildAndExpand(networkUuid)
                .toUriString();
        return restClient.get().uri(url)
            .retrieve().body(String.class);
    }

    public String getNetworkMatches(UUID networkUuid, String ruleToMatch) {
        Objects.requireNonNull(ruleToMatch);
        String networkBasePath = buildEndPointUrl(dynamicMappingServerBaseUri, API_VERSION, DYNAMIC_MAPPING_END_POINT_NETWORK);
        String url = UriComponentsBuilder.fromUriString(networkBasePath + NETWORK_MATCHES_URI)
                .buildAndExpand(networkUuid)
                .toUriString();

        return restClient.post().uri(url)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ruleToMatch)
            .retrieve().body(String.class);
    }
}
