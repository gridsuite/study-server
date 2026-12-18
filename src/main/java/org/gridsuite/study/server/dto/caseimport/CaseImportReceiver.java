/**
 * Copyright (c) 2022, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.dto.caseimport;

/**
 * @author Kevin Le Saulnier <kevin.lesaulnier at rte-france.com>
 */

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import java.util.List;
import java.util.UUID;

@Getter
@AllArgsConstructor
@NoArgsConstructor
public class CaseImportReceiver {
    private UUID studyUuid;
    private UUID rootNetworkUuid;
    private UUID caseUuid;
    private UUID originalCaseUuid;
    private UUID reportUuid;
    private String userId;
    private Long startTime;
    private CaseImportAction caseImportAction;
    private UUID loadflowParametersUuid;
    private List<ModificationInfo> modificationInfos;

    public CaseImportReceiver(UUID studyUuid, UUID rootNetworkUuid, UUID caseUuid, UUID originalCaseUuid,
                              UUID reportUuid, String userId, Long startTime, CaseImportAction caseImportAction) {
        this(studyUuid, rootNetworkUuid, caseUuid, originalCaseUuid, reportUuid, userId, startTime,
            caseImportAction, null, null);
    }
}
