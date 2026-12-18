/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.repository;

import org.gridsuite.study.server.dto.SpreadsheetParameters;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpreadsheetParametersEntityTest {

    @Test
    void testEntityCreationWithDefaultBuilder() {
        SpreadsheetParametersEntity spreadsheetParametersEntity = SpreadsheetParametersEntity.builder().build();
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBranchOperationalLimitGroup());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBranchBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadLineOperationalLimitGroup());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadLineBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadTwtOperationalLimitGroup());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadTwtBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorRegulatingTerminal());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBatteryRegulatingTerminal());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBatteryBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadLoadBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadSvcBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadShuntBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBusbarSectionBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBusNetworkComponents());
    }

    @Test
    void testEntityCreationWithBuilder() {
        SpreadsheetParametersEntity spreadsheetParametersEntity = SpreadsheetParametersEntity.builder()
            .spreadsheetLoadBranchOperationalLimitGroup(true)
            .spreadsheetLoadBranchBus(true)
            .spreadsheetLoadLineOperationalLimitGroup(true)
            .spreadsheetLoadLineBus(true)
            .spreadsheetLoadTwtOperationalLimitGroup(true)
            .spreadsheetLoadTwtBus(true)
            .spreadsheetLoadGeneratorRegulatingTerminal(true)
            .spreadsheetLoadGeneratorBus(true)
            .spreadsheetLoadBatteryRegulatingTerminal(true)
            .spreadsheetLoadBatteryBus(true)
            .spreadsheetLoadLoadBus(true)
            .spreadsheetLoadSvcBus(true)
            .spreadsheetLoadShuntBus(true)
            .spreadsheetLoadBusbarSectionBus(true)
            .spreadsheetLoadBusNetworkComponents(true)
            .build();
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBranchOperationalLimitGroup());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBranchBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadLineOperationalLimitGroup());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadLineBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadTwtOperationalLimitGroup());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadTwtBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorRegulatingTerminal());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBatteryRegulatingTerminal());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBatteryBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadLoadBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadSvcBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadShuntBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBusbarSectionBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBusNetworkComponents());
    }

    @Test
    void testToDto() {
        SpreadsheetParametersEntity spreadsheetParametersEntity = SpreadsheetParametersEntity.builder()
            .spreadsheetLoadBranchOperationalLimitGroup(true)
            .spreadsheetLoadBranchBus(true)
            .spreadsheetLoadLineOperationalLimitGroup(true)
            .spreadsheetLoadLineBus(true)
            .spreadsheetLoadTwtOperationalLimitGroup(true)
            .spreadsheetLoadTwtBus(true)
            .spreadsheetLoadGeneratorRegulatingTerminal(true)
            .spreadsheetLoadGeneratorBus(true)
            .spreadsheetLoadBatteryRegulatingTerminal(true)
            .spreadsheetLoadBatteryBus(true)
            .spreadsheetLoadLoadBus(true)
            .spreadsheetLoadSvcBus(true)
            .spreadsheetLoadShuntBus(true)
            .spreadsheetLoadBusbarSectionBus(true)
            .spreadsheetLoadBusNetworkComponents(true)
            .build();

        SpreadsheetParameters spreadsheetParameters = spreadsheetParametersEntity.toDto();
        assertTrue(spreadsheetParameters.getBranch().getOperationalLimitsGroups());
        assertTrue(spreadsheetParameters.getBranch().getBus());
        assertTrue(spreadsheetParameters.getLine().getOperationalLimitsGroups());
        assertTrue(spreadsheetParameters.getLine().getBus());
        assertTrue(spreadsheetParameters.getTwt().getOperationalLimitsGroups());
        assertTrue(spreadsheetParameters.getTwt().getBus());
        assertTrue(spreadsheetParameters.getGenerator().getRegulatingTerminal());
        assertTrue(spreadsheetParameters.getGenerator().getBus());
        assertTrue(spreadsheetParameters.getBattery().getRegulatingTerminal());
        assertTrue(spreadsheetParameters.getBattery().getBus());
        assertTrue(spreadsheetParameters.getLoad().getBus());
        assertTrue(spreadsheetParameters.getStaticVarCompensator().getBus());
        assertTrue(spreadsheetParameters.getShuntCompensator().getBus());
        assertTrue(spreadsheetParameters.getBusbarSection().getBus());
        assertTrue(spreadsheetParameters.getBus().getNetworkComponents());
    }

    @Test
    void testUpdatePartial() {
        SpreadsheetParametersEntity spreadsheetParametersEntity = SpreadsheetParametersEntity.builder().build();
        SpreadsheetParameters newParameters = SpreadsheetParameters.builder()
            .branch(SpreadsheetParameters.BranchSpreadsheetParameters.builder().operationalLimitsGroups(true).build())
            .generator(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().regulatingTerminal(true).build())
            .battery(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().regulatingTerminal(true).build())
            .build();

        spreadsheetParametersEntity.update(newParameters);
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBranchOperationalLimitGroup());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBranchBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadLineOperationalLimitGroup());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadLineBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadTwtOperationalLimitGroup());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadTwtBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorRegulatingTerminal());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBatteryRegulatingTerminal());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBatteryBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadLoadBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadSvcBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadShuntBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBusbarSectionBus());
        assertFalse(spreadsheetParametersEntity.isSpreadsheetLoadBusNetworkComponents());
    }

    @Test
    void testUpdateFull() {
        SpreadsheetParametersEntity spreadsheetParametersEntity = SpreadsheetParametersEntity.builder().build();
        SpreadsheetParameters newParameters = SpreadsheetParameters.builder()
            .branch(SpreadsheetParameters.BranchSpreadsheetParameters.builder().operationalLimitsGroups(true).bus(true).build())
            .line(SpreadsheetParameters.BranchSpreadsheetParameters.builder().operationalLimitsGroups(true).bus(true).build())
            .twt(SpreadsheetParameters.BranchSpreadsheetParameters.builder().operationalLimitsGroups(true).bus(true).build())
            .generator(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().regulatingTerminal(true).bus(true).build())
            .battery(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().regulatingTerminal(true).bus(true).build())
            .load(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .staticVarCompensator(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .shuntCompensator(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .busbarSection(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .bus(SpreadsheetParameters.BusSpreadsheetParameters.builder().networkComponents(true).build())
            .build();

        spreadsheetParametersEntity.update(newParameters);
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBranchOperationalLimitGroup());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBranchBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadLineOperationalLimitGroup());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadLineBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadTwtOperationalLimitGroup());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadTwtBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorRegulatingTerminal());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadGeneratorBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBatteryRegulatingTerminal());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBatteryBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadLoadBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadSvcBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadShuntBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBusbarSectionBus());
        assertTrue(spreadsheetParametersEntity.isSpreadsheetLoadBusNetworkComponents());
    }

    @Test
    void testGeneratorBusPartialUpdates() {
        SpreadsheetParametersEntity entity = SpreadsheetParametersEntity.builder()
            .spreadsheetLoadGeneratorRegulatingTerminal(true)
            .build();
        SpreadsheetParameters enableBus = SpreadsheetParameters.builder()
            .generator(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().bus(true).build())
            .build();
        assertTrue(entity.update(enableBus));
        assertTrue(entity.isSpreadsheetLoadGeneratorBus());
        assertTrue(entity.isSpreadsheetLoadGeneratorRegulatingTerminal());
        assertFalse(entity.update(enableBus));

        SpreadsheetParameters disableRegulatingTerminal = SpreadsheetParameters.builder()
            .generator(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().regulatingTerminal(false).build())
            .build();
        assertTrue(entity.update(disableRegulatingTerminal));
        assertTrue(entity.isSpreadsheetLoadGeneratorBus());
        assertFalse(entity.isSpreadsheetLoadGeneratorRegulatingTerminal());

        SpreadsheetParameters disableBus = SpreadsheetParameters.builder()
            .generator(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().bus(false).build())
            .build();
        assertTrue(entity.update(disableBus));
        assertFalse(entity.isSpreadsheetLoadGeneratorBus());
        assertFalse(entity.update(disableBus));
    }

    @Test
    void testLineBusPartialUpdates() {
        SpreadsheetParametersEntity entity = SpreadsheetParametersEntity.builder()
            .spreadsheetLoadLineOperationalLimitGroup(true)
            .build();
        SpreadsheetParameters enableBus = SpreadsheetParameters.builder()
            .line(SpreadsheetParameters.BranchSpreadsheetParameters.builder().bus(true).build())
            .build();
        assertTrue(entity.update(enableBus));
        assertTrue(entity.isSpreadsheetLoadLineBus());
        assertTrue(entity.isSpreadsheetLoadLineOperationalLimitGroup());
        assertFalse(entity.update(enableBus));

        SpreadsheetParameters disableOperationalLimitsGroups = SpreadsheetParameters.builder()
            .line(SpreadsheetParameters.BranchSpreadsheetParameters.builder().operationalLimitsGroups(false).build())
            .build();
        assertTrue(entity.update(disableOperationalLimitsGroups));
        assertTrue(entity.isSpreadsheetLoadLineBus());
        assertFalse(entity.isSpreadsheetLoadLineOperationalLimitGroup());

        SpreadsheetParameters disableBus = SpreadsheetParameters.builder()
            .line(SpreadsheetParameters.BranchSpreadsheetParameters.builder().bus(false).build())
            .build();
        assertTrue(entity.update(disableBus));
        assertFalse(entity.isSpreadsheetLoadLineBus());
        assertFalse(entity.update(disableBus));
    }

    @Test
    void testNewEquipmentBusPartialUpdates() {
        SpreadsheetParametersEntity entity = SpreadsheetParametersEntity.builder()
            .spreadsheetLoadBranchOperationalLimitGroup(true)
            .spreadsheetLoadTwtOperationalLimitGroup(true)
            .spreadsheetLoadBatteryRegulatingTerminal(true)
            .build();

        SpreadsheetParameters enableBuses = SpreadsheetParameters.builder()
            .branch(SpreadsheetParameters.BranchSpreadsheetParameters.builder().bus(true).build())
            .twt(SpreadsheetParameters.BranchSpreadsheetParameters.builder().bus(true).build())
            .battery(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().bus(true).build())
            .load(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .staticVarCompensator(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .shuntCompensator(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .busbarSection(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(true).build())
            .build();
        assertTrue(entity.update(enableBuses));
        assertTrue(entity.isSpreadsheetLoadBranchBus());
        assertTrue(entity.isSpreadsheetLoadBranchOperationalLimitGroup());
        assertTrue(entity.isSpreadsheetLoadTwtBus());
        assertTrue(entity.isSpreadsheetLoadTwtOperationalLimitGroup());
        assertTrue(entity.isSpreadsheetLoadBatteryBus());
        assertTrue(entity.isSpreadsheetLoadBatteryRegulatingTerminal());
        assertTrue(entity.isSpreadsheetLoadLoadBus());
        assertTrue(entity.isSpreadsheetLoadSvcBus());
        assertTrue(entity.isSpreadsheetLoadShuntBus());
        assertTrue(entity.isSpreadsheetLoadBusbarSectionBus());
        assertFalse(entity.update(enableBuses));

        SpreadsheetParameters disableBuses = SpreadsheetParameters.builder()
            .branch(SpreadsheetParameters.BranchSpreadsheetParameters.builder().bus(false).build())
            .twt(SpreadsheetParameters.BranchSpreadsheetParameters.builder().bus(false).build())
            .battery(SpreadsheetParameters.RegulatingEquipmentSpreadsheetParameters.builder().bus(false).build())
            .load(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(false).build())
            .staticVarCompensator(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(false).build())
            .shuntCompensator(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(false).build())
            .busbarSection(SpreadsheetParameters.BusLoadingSpreadsheetParameters.builder().bus(false).build())
            .build();
        assertTrue(entity.update(disableBuses));
        assertFalse(entity.isSpreadsheetLoadBranchBus());
        assertFalse(entity.isSpreadsheetLoadTwtBus());
        assertFalse(entity.isSpreadsheetLoadBatteryBus());
        assertFalse(entity.isSpreadsheetLoadLoadBus());
        assertFalse(entity.isSpreadsheetLoadSvcBus());
        assertFalse(entity.isSpreadsheetLoadShuntBus());
        assertFalse(entity.isSpreadsheetLoadBusbarSectionBus());
        assertTrue(entity.isSpreadsheetLoadBranchOperationalLimitGroup());
        assertTrue(entity.isSpreadsheetLoadTwtOperationalLimitGroup());
        assertTrue(entity.isSpreadsheetLoadBatteryRegulatingTerminal());
        assertFalse(entity.update(disableBuses));
    }
}
