/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CaseServiceTest {
    private static final String CASE_SERVER_URI = "http://case-server";

    @Mock(answer = RETURNS_DEEP_STUBS)
    private RestClient restClient;

    @Test
    void getCaseFormatReturnsFormatForCase() {
        UUID caseUuid = UUID.randomUUID();
        String expectedUrl = CASE_SERVER_URI + "/v1/cases/" + caseUuid + "/format";
        when(restClient.get().uri(expectedUrl).retrieve().body(String.class)).thenReturn("UCTE");
        clearInvocations(restClient.get());
        CaseService caseService = new CaseService(CASE_SERVER_URI, restClient);

        assertThat(caseService.getCaseFormat(caseUuid)).isEqualTo("UCTE");
        verify(restClient.get()).uri(expectedUrl);
    }
}
