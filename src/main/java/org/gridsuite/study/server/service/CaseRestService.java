/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.CASE_API_VERSION;
import static org.gridsuite.study.server.StudyConstants.DELIMITER;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class CaseRestService {
    @Setter
    private String caseServerBaseUri;

    private final RestClient restClient;

    public CaseRestService(@Value("${powsybl.services.case-server.base-uri:http://case-server/}") String caseServerBaseUri,
                           RestClient restClient) {
        this.caseServerBaseUri = caseServerBaseUri;
        this.restClient = restClient;
    }

    public Boolean caseExists(UUID caseUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + CASE_API_VERSION + "/cases/{caseUuid}/exists")
            .buildAndExpand(caseUuid)
            .toUriString();
        return restClient.get().uri(caseServerBaseUri + path, caseUuid)
            .retrieve().body(Boolean.class);
    }

    public void disableCaseExpiration(UUID caseUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + CASE_API_VERSION + "/cases/{caseUuid}/disableExpiration")
            .buildAndExpand(caseUuid)
            .toUriString();
        restClient.put().uri(caseServerBaseUri + path, caseUuid)
            .retrieve().toBodilessEntity();
    }

    public void deleteCase(UUID caseUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + CASE_API_VERSION + "/cases/{caseUuid}")
            .buildAndExpand(caseUuid)
            .toUriString();
        restClient.delete().uri(caseServerBaseUri + path, caseUuid)
            .retrieve().toBodilessEntity();
    }

    public UUID duplicateCase(UUID caseUuid, Boolean withExpiration) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + CASE_API_VERSION + "/cases/{uuid}/duplicate")
            .queryParam("withExpiration", withExpiration)
            .buildAndExpand(caseUuid)
            .toUriString();
        return restClient.post().uri(caseServerBaseUri + path, caseUuid)
            .retrieve().body(UUID.class);
    }

    public UUID createCase(String caseKey, String contentType) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + CASE_API_VERSION + "/cases")
            .queryParam("caseKey", caseKey)
            .queryParam("contentType", contentType)
            .build()
            .toUriString();
        return restClient.post().uri(caseServerBaseUri + path)
            .retrieve().body(UUID.class);
    }

    public ResponseEntity<byte[]> getCaseContent(UUID caseUuid) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + CASE_API_VERSION + "/cases/{caseUuid}")
            .buildAndExpand(caseUuid)
            .toUriString();
        return restClient.get().uri(caseServerBaseUri + path)
            .retrieve().toEntity(byte[].class);
    }
}
