/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.directory;

import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import org.gridsuite.study.server.dto.ElementAttributes;
import org.gridsuite.study.server.dto.ReferenceAttributes;
import org.gridsuite.study.server.dto.networkexport.PermissionType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.*;

import static org.gridsuite.study.server.StudyConstants.DELIMITER;
import static org.gridsuite.study.server.StudyConstants.DIRECTORY_API_VERSION;
import static org.gridsuite.study.server.StudyConstants.HEADER_USER_ID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class DirectoryRestService {
    public static final String PARAM_IDS = "ids";
    public static final String PARAM_ACCESS_TYPE = "accessType";
    public static final String PARAM_TARGET_DIRECTORY_UUID = "targetDirectoryUuid";
    public static final String PARAM_RECURSIVE_CHECK = "recursiveCheck";
    private static final String ELEMENT_REFERENCES_PATH = DELIMITER + DIRECTORY_API_VERSION + DELIMITER + "elements/{elementUuid}/references";
    private final RestClient restClient;

    @Setter
    @Getter
    private String directoryServerServerBaseUri;

    @Autowired
    public DirectoryRestService(@Value("${gridsuite.services.directory-server.base-uri:http://directory-server/}") String directoryServerServerBaseUri, RestClient restClient) {
        this.directoryServerServerBaseUri = directoryServerServerBaseUri;
        this.restClient = restClient;
    }

    public Map<UUID, String> getElementNames(Set<UUID> elementUuids) {
        String path = UriComponentsBuilder
            .fromPath(DELIMITER + DIRECTORY_API_VERSION + "/elements/names")
            .queryParam("ids", elementUuids)
            .queryParam("strictMode", "false") // to ignore non existing elements error
            .buildAndExpand()
            .toUriString();

        try {
            Map<UUID, String> elementNamesMap = restClient.get().uri(getDirectoryServerServerBaseUri() + path)
                .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
                .retrieve().body(new ParameterizedTypeReference<Map<UUID, String>>() { });
            return elementNamesMap != null ? elementNamesMap : Map.of();
        } catch (RestClientException _) {
            return Map.of();
        }
    }

    public String getElements(List<UUID> elementUuids, List<String> elementTypes, boolean strictMode, String userId) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + DIRECTORY_API_VERSION + "/elements")
            .queryParam("ids", elementUuids)
            .queryParam("elementTypes", elementTypes)
            .queryParam("strictMode", strictMode)
            .build().toUriString();
        return restClient.get().uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
            .retrieve().body(String.class);
    }

    public boolean elementExists(UUID directoryUuid, String elementName, String type) {
        UriComponentsBuilder pathBuilder = UriComponentsBuilder.fromPath(DELIMITER + DIRECTORY_API_VERSION + "/directories/{directoryUuid}/elements/{elementName}/types/{type}");
        String path = pathBuilder.buildAndExpand(directoryUuid, elementName, type).toUriString();

        ResponseEntity<Void> response = restClient.head().uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
            .retrieve().toBodilessEntity();
        return response.getStatusCode() == HttpStatus.OK;
    }

    public void createSharingLinks(@NonNull UUID elementUuid, @NonNull List<ReferenceAttributes> referencesAttributes, boolean recreate, String userId) {
        var path = UriComponentsBuilder.fromPath(
                ELEMENT_REFERENCES_PATH)
            .queryParam("recreate", recreate)
            .buildAndExpand(elementUuid)
            .toUriString();

        restClient.post().uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .body(referencesAttributes)
            .retrieve().toEntity(ElementAttributes.class);
    }

    public void removeSharingLinks(UUID sharedElementUuid, List<UUID> referenceUuids, String userId) {
        Objects.requireNonNull(referenceUuids);
        Objects.requireNonNull(sharedElementUuid);

        var path = UriComponentsBuilder.fromPath(
                        ELEMENT_REFERENCES_PATH)
                .queryParam(PARAM_IDS, referenceUuids)
                .buildAndExpand(sharedElementUuid)
                .toUriString();

        restClient.delete()
            .uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> {
                headers.set(HEADER_USER_ID, userId);
                headers.setContentType(MediaType.APPLICATION_JSON);
            })
            .retrieve().toEntity(ElementAttributes.class);
    }

    public void createElement(UUID directoryUuid, String description, UUID elementUuid, String elementName, String type, String userId, boolean allowNewName) {
        UriComponentsBuilder pathBuilder = UriComponentsBuilder.fromPath(DELIMITER + DIRECTORY_API_VERSION + "/directories/{directoryUuid}/elements");
        if (allowNewName) {
            pathBuilder.queryParam("allowNewName", true);
        }
        ElementAttributes elementAttributes = new ElementAttributes(elementUuid, elementName, type, userId, 0, description);
        String path = pathBuilder.buildAndExpand(directoryUuid).toUriString();

        restClient.post().uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .body(elementAttributes)
            .retrieve().toEntity(ElementAttributes.class);
    }

    public void checkPermission(List<UUID> elementUuids, UUID targetDirectoryUuid, String userId, PermissionType permissionType, boolean recursiveCheck) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + DIRECTORY_API_VERSION + "/elements/authorized")
            .queryParam(PARAM_ACCESS_TYPE, permissionType)
            .queryParam(PARAM_IDS, elementUuids)
            .queryParam(PARAM_TARGET_DIRECTORY_UUID, targetDirectoryUuid)
            .queryParam(PARAM_RECURSIVE_CHECK, recursiveCheck)
            .buildAndExpand()
            .toUriString();

        restClient.get().uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> headers.add(HEADER_USER_ID, userId))
            .retrieve().toBodilessEntity();
    }

    public void updateSharingLinks(@NonNull UUID elementUuid, @NonNull List<ReferenceAttributes> referencesAttributes, String userId) {
        var path = UriComponentsBuilder.fromPath(
                ELEMENT_REFERENCES_PATH)
            .buildAndExpand(elementUuid)
            .toUriString();

        restClient.put().uri(getDirectoryServerServerBaseUri() + path)
            .headers(headers -> headers.set(HEADER_USER_ID, userId))
            .contentType(MediaType.APPLICATION_JSON)
            .body(referencesAttributes)
            .retrieve().toBodilessEntity();
    }

    public int getUserCasesCount() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        String path = UriComponentsBuilder
                .fromPath(DELIMITER + DIRECTORY_API_VERSION + DELIMITER + "users/{userId}/cases/count")
                .buildAndExpand(userId)
                .toUriString();

        return Objects.requireNonNull(
                restClient.get()
                        .uri(directoryServerServerBaseUri + path)
                        .retrieve()
                        .body(Integer.class)
        );
    }
}
