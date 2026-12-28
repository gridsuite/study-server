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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NetworkConversionServiceTest {

    @Mock
    private NetworkConversionRestService networkConversionRestService;

    @Test
    void testGetCaseImportParameters() {
        UUID caseUuid = UUID.randomUUID();
        String response = "{\"format\":\"UCTE\"}";
        NetworkConversionService networkConversionService = new NetworkConversionService(networkConversionRestService);
        when(networkConversionRestService.getCaseImportParameters(caseUuid)).thenReturn(response);

        assertThat(networkConversionService.getCaseImportParameters(caseUuid)).isEqualTo(response);
    }
}
