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

import com.fasterxml.jackson.core.JsonProcessingException;
import org.gridsuite.study.server.dto.CompressionType;
import org.gridsuite.study.server.dto.RootNetworkInfos;
import org.gridsuite.study.server.dto.caseimport.CaseImportAction;
import org.gridsuite.study.server.dto.networkexport.NodeExportInfos;
import org.gridsuite.study.server.error.StudyException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.UncheckedIOException;
import java.util.Map;
import java.util.UUID;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NETWORK_EXPORT_FAILED;

@Service
public class NetworkConversionService {

    private final NetworkConversionRestService networkConversionRestService;

    @Autowired
    public NetworkConversionService(NetworkConversionRestService networkConversionRestService) {
        this.networkConversionRestService = networkConversionRestService;
    }

    /**
     * if *variantId* is not null, 2 variant will be created from network-conversion-server
     * - one variant for root node - INITIAL_VARIANT
     * - one variant cloned from the previous one for the 1st node - *variantId*
     */
    public void persistNetwork(RootNetworkInfos rootNetworkInfos, UUID studyUuid, String variantId, String userId, UUID importReportUuid, Map<String, Object> importParameters,
            CaseImportAction caseImportAction) {
        try {
            networkConversionRestService.persistNetwork(rootNetworkInfos, studyUuid, variantId, userId, importReportUuid, importParameters, caseImportAction);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String getExportFormats() {
        return networkConversionRestService.getExportFormats();
    }

    public UUID exportNetwork(UUID networkUuid, UUID studyUuid, String variantId, NodeExportInfos exportInfos, String format, CompressionType compression, String userId, String parametersJson) {

        try {
            return networkConversionRestService.exportNetwork(networkUuid, studyUuid, variantId, exportInfos, format, compression, userId, parametersJson);
        } catch (Exception e) {
            throw new StudyException(NETWORK_EXPORT_FAILED, e.getMessage());
        }
    }

    public ResponseEntity<Resource> downloadExportedNetworkFile(UUID exportUuid, String userId) {
        return networkConversionRestService.download(exportUuid, userId);
    }

    public void reindexStudyNetworkEquipments(UUID networkUuid) {
        networkConversionRestService.reindex(networkUuid);
    }

    public boolean checkStudyIndexationStatus(UUID networkUuid) {
        return networkConversionRestService.isIndexed(networkUuid);
    }

    public String getCaseImportParameters(UUID caseUuid) {
        return networkConversionRestService.getCaseImportParameters(caseUuid);
    }

}
