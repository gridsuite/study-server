/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.error;

import com.powsybl.ws.commons.error.BusinessErrorCode;

/**
 * @author Joris Mancini <joris.mancini_externe at rte-france.com>
 */
public enum StudyBusinessErrorCode implements BusinessErrorCode {
    NOT_FOUND("study.notFound"),
    NODE_NOT_FOUND("study.nodeNotFound"),
    COMPUTATION_RUNNING("study.computationRunning"),
    LOADFLOW_ERROR("study.loadflowError"),
    NOT_ALLOWED("study.notAllowed"),
    CANT_DELETE_ROOT_NODE("study.cantDeleteRootNode"),
    MOVE_NETWORK_MODIFICATION_FORBIDDEN("study.moveNetworkModificationForbidden"),
    BAD_NODE_TYPE("study.badNodeType"),
    NODE_NOT_BUILT("study.nodeNotBuilt"),
    NODE_NAME_ALREADY_EXIST("study.nodeNameAlreadyExist"),
    TIME_SERIES_BAD_TYPE("study.timeSeriesBadType"),
    NO_VOLTAGE_INIT_RESULTS_FOR_NODE("study.noVoltageInitResultsForNode"),
    MAX_NODE_BUILDS_EXCEEDED("study.maxNodeBuildsExceeded"),
    MAX_ELEMENTS_EXCEEDED("study.maxElementsExceeded"),
    ROOT_NETWORK_DELETE_FORBIDDEN("study.rootNetworkDeleteForbidden"),
    MAXIMUM_ROOT_NETWORK_BY_STUDY_REACHED("study.maximumRootNetworkByStudyReached"),
    MAXIMUM_TAG_LENGTH_EXCEEDED("study.maximumTagLengthExceeded"),
    NETWORK_EXPORT_FAILED("study.networkExportFailed"),
    TOO_MANY_NAD_CONFIGS("study.tooManyNadConfigs"),
    TOO_MANY_MAP_CARDS("study.tooManyMapCards"),
    ELEMENT_ALREADY_EXISTS("study.elementAlreadyExists"),
    UNPROCESSABLE_IMPORT_PARAMETER("study.unprocessableImportParameter"),
    MAX_OPERATION_TYPE_EXCEEDED("study.maxOperationTypeExceeded"),
    EXPORT_STUDY_ERROR("study.exportStudyError"),
    NODE_ACTIVITY_CONFLICT("study.nodeActivityConflict"),
    STUDY_ALREADY_EXISTS("study.alreadyExists");

    private final String value;

    StudyBusinessErrorCode(String value) {
        this.value = value;
    }

    @Override
    public String value() {
        return value;
    }
}
