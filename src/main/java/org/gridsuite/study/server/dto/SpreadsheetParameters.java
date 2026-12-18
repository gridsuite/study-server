/*
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Accessors(chain = true)
@Jacksonized
@Builder
public class SpreadsheetParameters {
    @JsonProperty("BRANCH")
    @JsonInclude(Include.NON_EMPTY)
    private BranchSpreadsheetParameters branch;

    @JsonProperty("LINE")
    @JsonInclude(Include.NON_EMPTY)
    private BranchSpreadsheetParameters line;

    @JsonProperty("TWO_WINDINGS_TRANSFORMER")
    @JsonInclude(Include.NON_EMPTY)
    private BranchSpreadsheetParameters twt;

    @JsonProperty("GENERATOR")
    @JsonInclude(Include.NON_EMPTY)
    private RegulatingEquipmentSpreadsheetParameters generator;

    @JsonProperty("BATTERY")
    @JsonInclude(Include.NON_EMPTY)
    private RegulatingEquipmentSpreadsheetParameters battery;

    @JsonProperty("LOAD")
    @JsonInclude(Include.NON_EMPTY)
    private BusLoadingSpreadsheetParameters load;

    @JsonProperty("STATIC_VAR_COMPENSATOR")
    @JsonInclude(Include.NON_EMPTY)
    private BusLoadingSpreadsheetParameters staticVarCompensator;

    @JsonProperty("SHUNT_COMPENSATOR")
    @JsonInclude(Include.NON_EMPTY)
    private BusLoadingSpreadsheetParameters shuntCompensator;

    @JsonProperty("BUSBAR_SECTION")
    @JsonInclude(Include.NON_EMPTY)
    private BusLoadingSpreadsheetParameters busbarSection;

    @JsonProperty("BUS")
    @JsonInclude(Include.NON_EMPTY)
    private BusSpreadsheetParameters bus;

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @Accessors(chain = true)
    @Jacksonized
    @SuperBuilder
    public static class BranchSpreadsheetParameters {
        @JsonInclude(Include.NON_NULL)
        private Boolean operationalLimitsGroups;

        @JsonInclude(Include.NON_NULL)
        private Boolean bus;
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @Accessors(chain = true)
    @Jacksonized
    @Builder
    public static class RegulatingEquipmentSpreadsheetParameters {
        @JsonInclude(Include.NON_NULL)
        private Boolean regulatingTerminal;

        @JsonInclude(Include.NON_NULL)
        private Boolean bus;
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @Accessors(chain = true)
    @Jacksonized
    @Builder
    public static class BusLoadingSpreadsheetParameters {
        @JsonInclude(Include.NON_NULL)
        private Boolean bus;
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @Accessors(chain = true)
    @Jacksonized
    @Builder
    public static class BusSpreadsheetParameters {
        @JsonInclude(Include.NON_NULL)
        private Boolean networkComponents;
    }
}
