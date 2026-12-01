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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.UUID;

/**
 * @author Maissa Souissi <maissa.souissi at rte-france.com>
 */

public class UserAdminServerStubs {
    public static final String QUOTA_CONSUME_URL_PATTERN = "/v1/users/.*/quota/.*/consume";
    public static final String QUOTA_RELEASE_URL_PATTERN = "/v1/users/.*/quota/.*/release";

    private final WireMockServer wireMock;

    public UserAdminServerStubs(WireMockServer wireMock) {
        this.wireMock = wireMock;
        // Stub the consumeQuota and releaseQuotaId endpoints used by all computation runs
        wireMock.stubFor(WireMock.post(WireMock.urlPathMatching(QUOTA_CONSUME_URL_PATTERN))
            .willReturn(WireMock.ok()
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("\"" + UUID.randomUUID() + "\"")));
        wireMock.stubFor(WireMock.post(WireMock.urlPathMatching(QUOTA_RELEASE_URL_PATTERN))
            .willReturn(WireMock.ok()));
    }

    public void verifyGetUserProfile(String userId) {
        WireMockUtilsCriteria.verifyGetRequest(wireMock, "/v1/users/" + userId + "/profile", Map.of());
    }

    public UUID stubGetUserProfile(String userId) {
        return wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/users/" + userId + "/profile"))
            .willReturn(WireMock.ok())).getId();
    }

    public UUID stubConsumeQuotaExceeded(String userId) {
        return wireMock.stubFor(WireMock.post(WireMock.urlPathMatching("/v1/users/" + userId + "/quota/.*/consume"))
            .willReturn(WireMock.status(HttpStatus.TOO_MANY_REQUESTS.value()))).getId();
    }

    public void verifyReleaseQuota(String userId, UUID quotaId, int count) {
        wireMock.verify(count, WireMock.postRequestedFor(WireMock.urlPathEqualTo("/v1/users/" + userId + "/quota/" + quotaId + "/release")));
    }

    public UUID stubGetUserProfile(String userId, String profileJson) {
        return wireMock.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/users/" + userId + "/profile"))
            .willReturn(WireMock.ok().withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).withBody(profileJson))).getId();
    }
}
