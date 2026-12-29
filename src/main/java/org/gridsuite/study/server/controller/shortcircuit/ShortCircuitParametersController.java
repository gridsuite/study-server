/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller.shortcircuit;

import org.gridsuite.study.server.StudyApi;
import org.gridsuite.study.server.service.shortcircuit.ShortCircuitService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/" + StudyApi.API_VERSION + "/shortcircuit")
public class ShortCircuitParametersController {
    private final ShortCircuitService shortCircuitService;

    public ShortCircuitParametersController(ShortCircuitService shortCircuitService) {
        this.shortCircuitService = shortCircuitService;
    }

    @GetMapping(value = "/parameters/specific-parameters")
    @PreAuthorize("true")
    public ResponseEntity<String> getSpecificParameters() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(shortCircuitService.getSpecificParameters());
    }
}
