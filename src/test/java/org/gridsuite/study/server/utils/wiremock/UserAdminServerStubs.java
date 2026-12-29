/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.utils.wiremock;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.UUID;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */

public class UserAdminServerStubs {
    private static final String HEADER_USER_ID = "userId";
    public static final String QUOTA_CONSUME_URL_PATTERN = "/v1/users/.*/quota/.*/consume";
    public static final String QUOTA_RELEASE_URL_PATTERN = "/v1/users/.*/quota/.*/release";

    public static final String QUOTA_STATE_URL_PATTERN = "/v1/users/.*/quota/state";

    private final WireMockServer wireMock;

    public UserAdminServerStubs(WireMockServer wireMock) {
        this.wireMock = wireMock;
        // Stub the consumeQuota and releaseQuotaId endpoints used by all computation runs
        wireMock.stubFor(WireMock.post(WireMock.urlPathMatching(QUOTA_CONSUME_URL_PATTERN))
            .withHeader(HEADER_USER_ID, WireMock.matching(".+"))
            .willReturn(WireMock.ok()
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("\"" + UUID.randomUUID() + "\"")));
        wireMock.stubFor(WireMock.post(WireMock.urlPathMatching(QUOTA_RELEASE_URL_PATTERN))
            .withHeader(HEADER_USER_ID, WireMock.matching(".+"))
            .willReturn(WireMock.ok()));
        // No quota by default, auto-stubbed so that the cases quota check does not need explicit stubbing
        wireMock.stubFor(WireMock.get(WireMock.urlPathMatching(QUOTA_STATE_URL_PATTERN))
            .withHeader(HEADER_USER_ID, WireMock.matching(".+"))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).withBody("{}")));
    }

    public void verifyGetUserQuotaState(String userId) {
        WireMockUtilsCriteria.verifyGetRequest(wireMock, "/v1/users/" + userId + "/quota/state", Map.of());
    }

    public void stubGetUserQuotaState(String userId, String quotaStateJson) {
        wireMock.stubFor(WireMock.get(WireMock.urlPathMatching("/v1/users/" + userId + "/quota/state"))
            .withHeader(HEADER_USER_ID, WireMock.equalTo(userId))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).withBody(quotaStateJson)));
    }

    public void verifyGetCasesAlertThreshold() {
        WireMockUtilsCriteria.verifyGetRequest(wireMock, "/v1/cases-alert-threshold", Map.of());
    }

    public void stubGetCasesAlertThreshold(int threshold) {
        wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases-alert-threshold"))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).withBody(String.valueOf(threshold))));
    }

    public void verifyGetUserProfile(String userId) {
        WireMockUtilsCriteria.verifyGetRequest(wireMock, "/v1/users/" + userId + "/profile", Map.of());
    }

    public UUID stubGetUserProfile(String userId) {
        return wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/users/" + userId + "/profile"))
            .withHeader(HEADER_USER_ID, WireMock.equalTo(userId))
            .willReturn(WireMock.ok())).getId();
    }

    public UUID stubGetUserProfile(String userId, String profileJson) {
        return wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/users/" + userId + "/profile"))
            .withHeader(HEADER_USER_ID, WireMock.equalTo(userId))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).withBody(profileJson))).getId();
    }
}
