/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.repository;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;
import lombok.Builder.Default;
import org.gridsuite.study.server.dto.SpreadsheetParameters;
import org.gridsuite.study.server.dto.SpreadsheetParameters.BranchSpreadsheetParameters;
import org.gridsuite.study.server.dto.SpreadsheetParameters.BusLoadingSpreadsheetParameters;
import org.gridsuite.study.server.dto.SpreadsheetParameters.BusSpreadsheetParameters;
import org.gridsuite.study.server.dto.SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters;

@Embeddable
@NoArgsConstructor
@AllArgsConstructor
@Data
@Builder
public class SpreadsheetParametersEntity {
    @Column(name = "sp_load_branch_olg", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadBranchOperationalLimitGroup = false;

    @Column(name = "sp_load_branch_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadBranchBus = false;

    @Column(name = "sp_load_line_olg", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadLineOperationalLimitGroup = false;

    @Column(name = "sp_load_line_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadLineBus = false;

    @Column(name = "sp_load_twt_olg", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadTwtOperationalLimitGroup = false;

    @Column(name = "sp_load_twt_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadTwtBus = false;

    @Column(name = "sp_load_generator_rt", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadGeneratorRegulatingTerminal = false;

    @Column(name = "sp_load_generator_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadGeneratorBus = false;

    @Column(name = "sp_load_battery_rt", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadBatteryRegulatingTerminal = false;

    @Column(name = "sp_load_battery_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadBatteryBus = false;

    @Column(name = "sp_load_load_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadLoadBus = false;

    @Column(name = "sp_load_svc_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadSvcBus = false;

    @Column(name = "sp_load_shunt_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadShuntBus = false;

    @Column(name = "sp_load_busbar_section_bus", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadBusbarSectionBus = false;

    @Column(name = "sp_load_bus_nc", nullable = false, columnDefinition = "boolean default false")
    @Default
    private boolean spreadsheetLoadBusNetworkComponents = false;

    public SpreadsheetParameters toDto() {
        return new SpreadsheetParameters(
            new BranchSpreadsheetParameters(this.spreadsheetLoadBranchOperationalLimitGroup, this.spreadsheetLoadBranchBus),
            new BranchSpreadsheetParameters(this.spreadsheetLoadLineOperationalLimitGroup, this.spreadsheetLoadLineBus),
            new BranchSpreadsheetParameters(this.spreadsheetLoadTwtOperationalLimitGroup, this.spreadsheetLoadTwtBus),
            new RegulatingEquipmentSpreadsheetParameters(this.spreadsheetLoadGeneratorRegulatingTerminal, this.spreadsheetLoadGeneratorBus),
            new RegulatingEquipmentSpreadsheetParameters(this.spreadsheetLoadBatteryRegulatingTerminal, this.spreadsheetLoadBatteryBus),
            new BusLoadingSpreadsheetParameters(this.spreadsheetLoadLoadBus),
            new BusLoadingSpreadsheetParameters(this.spreadsheetLoadSvcBus),
            new BusLoadingSpreadsheetParameters(this.spreadsheetLoadShuntBus),
            new BusLoadingSpreadsheetParameters(this.spreadsheetLoadBusbarSectionBus),
            new BusSpreadsheetParameters(this.spreadsheetLoadBusNetworkComponents)
        );
    }

    /**
     * @return {@code true} if the update has modified the parameters, {@code false} otherwise.
     */
    public boolean update(@NonNull final SpreadsheetParameters dto) {
        boolean modified = false;
        final BranchSpreadsheetParameters branchParams = dto.getBranch();
        if (branchParams != null) {
            if (branchParams.getOperationalLimitsGroups() != null && this.spreadsheetLoadBranchOperationalLimitGroup != branchParams.getOperationalLimitsGroups()) {
                modified = true;
                this.spreadsheetLoadBranchOperationalLimitGroup = branchParams.getOperationalLimitsGroups();
            }
            if (branchParams.getBus() != null && this.spreadsheetLoadBranchBus != branchParams.getBus()) {
                modified = true;
                this.spreadsheetLoadBranchBus = branchParams.getBus();
            }
        }
        final BranchSpreadsheetParameters lineParams = dto.getLine();
        if (lineParams != null) {
            if (lineParams.getOperationalLimitsGroups() != null && this.spreadsheetLoadLineOperationalLimitGroup != lineParams.getOperationalLimitsGroups()) {
                modified = true;
                this.spreadsheetLoadLineOperationalLimitGroup = lineParams.getOperationalLimitsGroups();
            }
            if (lineParams.getBus() != null && this.spreadsheetLoadLineBus != lineParams.getBus()) {
                modified = true;
                this.spreadsheetLoadLineBus = lineParams.getBus();
            }
        }
        final BranchSpreadsheetParameters twtParams = dto.getTwt();
        if (twtParams != null) {
            if (twtParams.getOperationalLimitsGroups() != null && this.spreadsheetLoadTwtOperationalLimitGroup != twtParams.getOperationalLimitsGroups()) {
                modified = true;
                this.spreadsheetLoadTwtOperationalLimitGroup = twtParams.getOperationalLimitsGroups();
            }
            if (twtParams.getBus() != null && this.spreadsheetLoadTwtBus != twtParams.getBus()) {
                modified = true;
                this.spreadsheetLoadTwtBus = twtParams.getBus();
            }
        }
        final RegulatingEquipmentSpreadsheetParameters generatorParams = dto.getGenerator();
        if (generatorParams != null) {
            if (generatorParams.getRegulatingTerminal() != null && this.spreadsheetLoadGeneratorRegulatingTerminal != generatorParams.getRegulatingTerminal()) {
                modified = true;
                this.spreadsheetLoadGeneratorRegulatingTerminal = generatorParams.getRegulatingTerminal();
            }
            if (generatorParams.getBus() != null && this.spreadsheetLoadGeneratorBus != generatorParams.getBus()) {
                modified = true;
                this.spreadsheetLoadGeneratorBus = generatorParams.getBus();
            }
        }
        final RegulatingEquipmentSpreadsheetParameters batteryParams = dto.getBattery();
        if (batteryParams != null) {
            if (batteryParams.getRegulatingTerminal() != null && this.spreadsheetLoadBatteryRegulatingTerminal != batteryParams.getRegulatingTerminal()) {
                modified = true;
                this.spreadsheetLoadBatteryRegulatingTerminal = batteryParams.getRegulatingTerminal();
            }
            if (batteryParams.getBus() != null && this.spreadsheetLoadBatteryBus != batteryParams.getBus()) {
                modified = true;
                this.spreadsheetLoadBatteryBus = batteryParams.getBus();
            }
        }
        final BusLoadingSpreadsheetParameters loadParams = dto.getLoad();
        if (loadParams != null && loadParams.getBus() != null && this.spreadsheetLoadLoadBus != loadParams.getBus()) {
            modified = true;
            this.spreadsheetLoadLoadBus = loadParams.getBus();
        }
        final BusLoadingSpreadsheetParameters svcParams = dto.getStaticVarCompensator();
        if (svcParams != null && svcParams.getBus() != null && this.spreadsheetLoadSvcBus != svcParams.getBus()) {
            modified = true;
            this.spreadsheetLoadSvcBus = svcParams.getBus();
        }
        final BusLoadingSpreadsheetParameters shuntParams = dto.getShuntCompensator();
        if (shuntParams != null && shuntParams.getBus() != null && this.spreadsheetLoadShuntBus != shuntParams.getBus()) {
            modified = true;
            this.spreadsheetLoadShuntBus = shuntParams.getBus();
        }
        final BusLoadingSpreadsheetParameters busbarSectionParams = dto.getBusbarSection();
        if (busbarSectionParams != null && busbarSectionParams.getBus() != null && this.spreadsheetLoadBusbarSectionBus != busbarSectionParams.getBus()) {
            modified = true;
            this.spreadsheetLoadBusbarSectionBus = busbarSectionParams.getBus();
        }
        final BusSpreadsheetParameters busParams = dto.getBus();
        if (busParams != null) {
            if (busParams.getNetworkComponents() != null && this.spreadsheetLoadBusNetworkComponents != busParams.getNetworkComponents()) {
                modified = true;
                this.spreadsheetLoadBusNetworkComponents = busParams.getNetworkComponents();
            }
        }
        return modified;
    }
}
