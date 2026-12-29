/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.dto.QuotaState;
import org.gridsuite.study.server.dto.QuotaType;
import org.gridsuite.study.server.dto.UserProfileInfos;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;
import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.DELIMITER;
import static org.gridsuite.study.server.StudyConstants.USER_ADMIN_API_VERSION;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class UserAdminRestService {
    private static final String USERS_PROFILE_URI = "/users/{sub}/profile";
    private static final String USERS_QUOTA_URI = "/users/{sub}/quota";
    private static final String USERS_QUOTA_STATE_URI = USERS_QUOTA_URI + "/state";
    private static final String USERS_CONSUME_QUOTA_URI = USERS_QUOTA_URI + "/{operation}/consume";
    private static final String USERS_RELEASE_QUOTA_URI = USERS_QUOTA_URI + "/{quotaId}/release";
    private static final String CASES_ALERT_THRESHOLD_URI = "/cases-alert-threshold";

    private final RestClient restClient;
    private String userAdminServerBaseUri;

    public UserAdminRestService(@Value("${gridsuite.services.user-admin-server.base-uri:http://user-admin-server/}") String userAdminServerBaseUri,
                                RestClient restClient) {
        this.userAdminServerBaseUri = userAdminServerBaseUri;
        this.restClient = restClient;
    }

    public void setUserAdminServerBaseUri(String serverBaseUri) {
        this.userAdminServerBaseUri = serverBaseUri;
    }

    public UserProfileInfos getUserProfile(String sub) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + USER_ADMIN_API_VERSION + USERS_PROFILE_URI)
                .buildAndExpand(sub).toUriString();
        return restClient.get().uri(userAdminServerBaseUri + path).retrieve().body(UserProfileInfos.class);
    }

    public Map<QuotaType, QuotaState> getUserQuotaState(String sub) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + USER_ADMIN_API_VERSION + USERS_QUOTA_STATE_URI)
                .buildAndExpand(sub).toUriString();
        return restClient.get().uri(userAdminServerBaseUri + path)
                .retrieve().body(new ParameterizedTypeReference<Map<QuotaType, QuotaState>>() { });
    }

    public Integer getCasesAlertThreshold() {
        String path = UriComponentsBuilder.fromPath(DELIMITER + USER_ADMIN_API_VERSION + CASES_ALERT_THRESHOLD_URI)
                .toUriString();
        return restClient.get().uri(userAdminServerBaseUri + path).retrieve().body(Integer.class);
    }

    public UUID consumeQuota(String sub, QuotaType quotaType) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + USER_ADMIN_API_VERSION + USERS_CONSUME_QUOTA_URI)
                .buildAndExpand(sub, quotaType).toUriString();
        return restClient.post().uri(userAdminServerBaseUri + path).retrieve().body(UUID.class);
    }

    public void releaseQuotaId(String sub, UUID quotaId) {
        String path = UriComponentsBuilder.fromPath(DELIMITER + USER_ADMIN_API_VERSION + USERS_RELEASE_QUOTA_URI)
                .buildAndExpand(sub, quotaId).toUriString();
        restClient.post().uri(userAdminServerBaseUri + path).retrieve().toBodilessEntity();
    }
}
