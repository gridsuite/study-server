/**
 * Copyright (c) 2022, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.service;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */

import org.gridsuite.study.server.error.StudyException;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.UUID;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;

@Service
public class CaseService {

    private final CaseRestService caseRestService;

    public CaseService(CaseRestService caseRestService) {
        this.caseRestService = caseRestService;
    }

    public Boolean caseExists(UUID caseUuid) {
        return caseRestService.caseExists(caseUuid);
    }

    /**
     * Sometimes we set an expiration delay to a newly created case, to be sure it will be removed if it's not used later.
     * Once the study creation is successful, we want to remove this expiration delay, to make the associated case persist.
     */
    public void disableCaseExpiration(UUID caseUuid) {
        caseRestService.disableCaseExpiration(caseUuid);
    }

    public void deleteCase(UUID caseUuid) {
        caseRestService.deleteCase(caseUuid);
    }

    public UUID duplicateCase(UUID caseUuid, Boolean withExpiration) {
        return caseRestService.duplicateCase(caseUuid, withExpiration);
    }

    public void assertCaseExists(UUID caseUuid) {
        if (caseUuid != null && Boolean.FALSE.equals(caseExists(caseUuid))) {
            throw new StudyException(NOT_FOUND, "The case '" + caseUuid + "' does not exist");
        }
    }

    public UUID createCase(String caseKey, String contentType) {
        return caseRestService.createCase(caseKey, contentType);
    }

    public ResponseEntity<byte[]> getCaseContent(UUID caseUuid) {
        return caseRestService.getCaseContent(caseUuid);
    }
}
