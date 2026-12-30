/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.utils.wiremock;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Compares decoded report-server query parameters and removes the verified request event. */
public final class ReportLogSearchWireMockVerifier {
    private ReportLogSearchWireMockVerifier() {
        throw new IllegalStateException("Utility class");
    }

    /** Verifies one request's complete query map, including the absence of unexpected parameters. */
    public static void verifyGetRequest(WireMockServer wireMockServer, String urlPath, Map<String, List<String>> expectedQueryParams) {
        var requestPattern = WireMock.getRequestedFor(WireMock.urlPathEqualTo(urlPath));
        List<LoggedRequest> requests = wireMockServer.findAll(requestPattern);
        assertEquals(1, requests.size(), "Expected exactly one report-server request to " + urlPath);

        Map<String, List<String>> actualQueryParams = requests.getFirst().getQueryParams().entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().values().stream().sorted().toList(),
                (first, second) -> first, TreeMap::new));
        Map<String, List<String>> sortedExpectedQueryParams = expectedQueryParams.entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().stream().sorted().toList(),
                (first, second) -> first, TreeMap::new));

        assertEquals(sortedExpectedQueryParams, actualQueryParams, "Unexpected report-server query parameters");
        wireMockServer.removeServeEventsMatching(requestPattern.build());
    }
}
