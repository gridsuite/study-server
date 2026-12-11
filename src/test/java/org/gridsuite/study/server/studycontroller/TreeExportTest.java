/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.studycontroller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.gridsuite.study.server.dto.networkexport.PermissionType;
import org.gridsuite.study.server.dto.studyexport.TreeExportInfos;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.service.ActionsService;
import org.gridsuite.study.server.service.FilterService;
import org.gridsuite.study.server.utils.wiremock.WireMockUtilsCriteria;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatcher;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.gridsuite.study.server.StudyConstants.HEADER_USER_ID;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Ghazwa Rehili <ghazwa.rehili at rte-france.com>
 */
class TreeExportTest extends StudyTestBase {

    private static final String GROUP_MODIFICATIONS_URL = "/v1/containers/[^/]+/network-modifications";
    private static final String SPREADSHEET_CONFIG_COLLECTION_URL = "/v1/spreadsheet-config-collections/[^/]+";
    private static final String SPREADSHEET_CONFIG_COLLECTION_JSON = "{\"spreadsheetConfigs\":[{\"name\":\"Lines\",\"sheetType\":\"LINE\",\"columns\":[]}],\"nodeAliases\":[]}";
    private static final String PARAMETERS_JSON = "{\"reactiveSlacksThreshold\":0.0,"
            + "\"shuntCompensatorActivationThreshold\":0.0,\"updateBusVoltage\":false,"
            + "\"penaltyInvestReaPos\":0.0,\"penaltyInvestReaNeg\":0.0,"
            + "\"penaltyActivePower\":0.0,\"penaltyUnitsReactive\":0.0}";

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FilterService filterService;

    @Autowired
    private ActionsService actionsService;

    @Test
    void testExportStudy() throws Exception {
        // Create a study
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        ReflectionTestUtils.setField(caseService, "caseServerBaseUri", wireMockServer.baseUrl());
        // Stub the read-permission check on the study
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.OK.value());
        stubJsonGet(SPREADSHEET_CONFIG_COLLECTION_URL, SPREADSHEET_CONFIG_COLLECTION_JSON);
        // Stub the case content download used during export
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(WireMock.aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/octet-stream")
                        .withBody("dummy case content".getBytes())));
        // Stub the computation parameters and network modifications fetches
        computationServerStubs.stubGetParametersAny(PARAMETERS_JSON);
        stubJsonGet(GROUP_MODIFICATIONS_URL, "[]");
        // Export as zip
        MvcResult result = mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andReturn();
        // Verify the response contains data
        byte[] archiveContent = result.getResponse().getContentAsByteArray();
        assertNotNull(archiveContent);
        assertTrue(archiveContent.length > 0);
        TreeExportInfos exportInfos = null;
        String spreadsheetConfigCollection = null;
        List<String> zipEntryNames = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveContent))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zipEntryNames.add(entry.getName());
                if ("tree.json".equals(entry.getName())) {
                    exportInfos = objectMapper.readValue(zis.readAllBytes(), TreeExportInfos.class);
                }
                if ("spreadsheets/spreadsheetConfigCollection.json".equals(entry.getName())) {
                    spreadsheetConfigCollection = new String(zis.readAllBytes());
                }
            }
        }
        // Verify export structure
        assertNotNull(exportInfos);
        assertEquals(studyUuid, exportInfos.studyUuid());
        assertNotNull(exportInfos.rootNetworks());
        assertEquals(1, exportInfos.rootNetworks().size());
        assertNotNull(exportInfos.rootNetworks().getFirst().importParameters());
        assertEquals(0, exportInfos.rootNetworks().getFirst().index());
        assertNotNull(exportInfos.nodeTree());
        assertEquals("ROOT", exportInfos.nodeTree().type());
        assertNotNull(exportInfos.nodeTree().children());
        assertEquals(1, exportInfos.nodeTree().children().size());
        // Verify the cases/ directory: one subfolder per root network case, named after its UUID,
        // containing the case content file under its exported case name
        UUID rootNetworkCaseUuid = exportInfos.rootNetworks().getFirst().caseInfos().getCaseUuid();
        String rootNetworkCaseName = exportInfos.rootNetworks().getFirst().caseInfos().getCaseName();
        String expectedCaseEntry = "cases/" + rootNetworkCaseUuid + "/" + rootNetworkCaseName;
        assertEquals(List.of(expectedCaseEntry), zipEntryNames.stream().filter(name -> name.startsWith("cases/")).toList());
        assertTrue(zipEntryNames.containsAll(List.of("computationParameters/filters.json", "computationParameters/contingencyList.json",
                "networkModifications/" + exportInfos.nodeTree().children().getFirst().modificationGroupUuid() + ".json")));
        assertFalse(zipEntryNames.contains("networkModifications/filters.json"));
        assertFalse(zipEntryNames.contains("networkModifications/loadFlowParameters.json"));
        assertFalse(zipEntryNames.contains("networkModifications/contingencyList.json"));
        assertEquals(SPREADSHEET_CONFIG_COLLECTION_JSON, spreadsheetConfigCollection);
        assertFalse(zipEntryNames.contains("spreadsheets/filters.json"));
        // Verify the case content download call
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/cases/" + CASE_UUID, false, Map.of(), 1);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
        // Verify the computation parameters and network modifications fetches
        computationServerStubs.verifyParametersGetAny(6);
        verifyGetGroupModifications();
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, SPREADSHEET_CONFIG_COLLECTION_URL, true, Map.of(), 1);
    }

    @Test
    void testExportStudyWithFilterAndContingencyList() throws Exception {
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        ReflectionTestUtils.setField(caseService, "caseServerBaseUri", wireMockServer.baseUrl());
        filterService.setBaseUri(wireMockServer.baseUrl());
        actionsService.setActionsServerBaseUri(wireMockServer.baseUrl());
        UUID filterA = UUID.randomUUID();
        UUID filterB = UUID.randomUUID();
        UUID filterC = UUID.randomUUID();
        UUID deletedFilter = UUID.randomUUID();
        UUID identifierList = UUID.randomUUID();
        UUID filterBasedList = UUID.randomUUID();
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.OK.value());
        stubJsonGet(SPREADSHEET_CONFIG_COLLECTION_URL, SPREADSHEET_CONFIG_COLLECTION_JSON);
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(WireMock.aResponse().withStatus(200).withHeader("Content-Type", "application/octet-stream").withBody("dummy case content".getBytes())));
        computationServerStubs.stubGetParametersAny("{"
                + "\"reactiveSlacksThreshold\":0.0,\"shuntCompensatorActivationThreshold\":0.0,"
                + "\"updateBusVoltage\":false,\"penaltyInvestReaPos\":0.0,\"penaltyInvestReaNeg\":0.0,"
                + "\"penaltyActivePower\":0.0,\"penaltyUnitsReactive\":0.0,"
                + "\"contingencyListsInfos\":[{\"contingencyLists\":[\"" + identifierList + "\"],\"activated\":true}],"
                + "\"sensitivityInjectionsSet\":[{\"monitoredBranches\":[\"" + filterA + "\"],\"injections\":[\"" + deletedFilter + "\"],"
                + "\"contingencies\":[\"" + filterBasedList + "\"]}],"
                + "\"variableQGenerators\":[{\"filterId\":\"" + filterA + "\",\"filterName\":\"nameA\"}],"
                + "\"filters\":[\"" + filterA + "\"]}");
        String filterAJson = "{\"id\":\"" + filterA + "\",\"type\":\"EXPERT\",\"rules\":{\"dataType\":\"COMBINATOR\",\"rules\":["
                + "{\"dataType\":\"FILTER_UUID\",\"field\":\"ID\",\"operator\":\"IS_PART_OF\",\"values\":[\"" + filterC + "\"]}]}}";
        String filterBJson = "{\"id\":\"" + filterB + "\",\"type\":\"IDENTIFIER_LIST\"}";
        String filterCJson = "{\"id\":\"" + filterC + "\",\"type\":\"IDENTIFIER_LIST\"}";
        // filterB is referenced by the filter based contingency list, filterC by filterA, deletedFilter does not exist anymore
        stubJsonGet("/v1/contingency-lists/filter-uuids", "[\"" + filterB + "\"]");
        stubJsonGet("/v1/filters/referenced-filter-uuids", "[\"" + filterC + "\"]");
        stubJsonGet("/v1/filters/metadata", "[" + filterAJson + "," + filterBJson + "," + filterCJson + "]");
        stubJsonGet(GROUP_MODIFICATIONS_URL, "[]");
        String identifierListJson = "{\"id\":\"" + identifierList + "\",\"type\":\"IDENTIFIERS\",\"identifiersListByNetwork\":[]}";
        String filterBasedListJson = "{\"id\":\"" + filterBasedList + "\",\"type\":\"FILTERS\",\"filters\":[{\"id\":\"" + filterB + "\"}],"
                + "\"selectedEquipmentTypesByFilter\":[{\"filterId\":\"" + filterB + "\",\"equipmentTypes\":[\"LINE\"]}]}";
        wireMockServer.stubFor(WireMock.post(WireMock.urlPathEqualTo("/v1/contingency-lists"))
                .willReturn(WireMock.okJson("[" + identifierListJson + "," + filterBasedListJson + "]")));
        Map<UUID, String> names = Map.of(filterA, "nameA", filterB, "nameB", filterC, "nameC", identifierList, "nameI", filterBasedList, "nameF");
        wireMockStubs.directoryServer.stubGetElementNames(objectMapper.writeValueAsString(names));

        MvcResult result = mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, String> zipContents = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zipContents.put(entry.getName(), new String(zis.readAllBytes()));
            }
        }
        Set<JsonNode> expectedFilters = Set.of(
                objectMapper.readTree("{\"uuid\":\"" + filterA + "\",\"name\":\"nameA\",\"content\":" + filterAJson + "}"),
                objectMapper.readTree("{\"uuid\":\"" + filterB + "\",\"name\":\"nameB\",\"content\":" + filterBJson + "}"),
                objectMapper.readTree("{\"uuid\":\"" + filterC + "\",\"name\":\"nameC\",\"content\":" + filterCJson + "}"));
        Set<JsonNode> expectedContingencyLists = Set.of(
                objectMapper.readTree("{\"uuid\":\"" + identifierList + "\",\"name\":\"nameI\",\"content\":" + identifierListJson + "}"),
                objectMapper.readTree("{\"uuid\":\"" + filterBasedList + "\",\"name\":\"nameF\",\"content\":" + filterBasedListJson + "}"));
        assertEquals(expectedFilters, readJson(zipContents.get("computationParameters/filters.json")));
        assertEquals(expectedContingencyLists, readJson(zipContents.get("computationParameters/contingencyList.json")));

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/cases/" + CASE_UUID, false, Map.of(), 1);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
        computationServerStubs.verifyParametersGetAny(6);
        verifyGetGroupModifications();
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, SPREADSHEET_CONFIG_COLLECTION_URL, true, Map.of(), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/contingency-lists/filter-uuids", false, Map.of("ids", WireMock.matching(".*")), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/filters/referenced-filter-uuids", false, Map.of("ids", WireMock.matching(".*")), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/filters/metadata", false, Map.of("ids", WireMock.matching(".*")), 1);
        WireMockUtilsCriteria.verifyPostRequest(wireMockServer, "/v1/contingency-lists", Map.of(), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/elements/names", false, Map.of("ids", WireMock.matching(".*"), "strictMode", WireMock.equalTo("false")), 1);
    }

    @Test
    void testExportStudyWithModificationsReferences() throws Exception {
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        ReflectionTestUtils.setField(caseService, "caseServerBaseUri", wireMockServer.baseUrl());
        filterService.setBaseUri(wireMockServer.baseUrl());
        UUID filterA = UUID.randomUUID();
        UUID filterB = UUID.randomUUID();
        UUID filterC = UUID.randomUUID();
        UUID loadFlowParameters = UUID.randomUUID();
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.OK.value());
        stubJsonGet(SPREADSHEET_CONFIG_COLLECTION_URL, SPREADSHEET_CONFIG_COLLECTION_JSON);
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(WireMock.aResponse().withStatus(200).withHeader("Content-Type", "application/octet-stream").withBody("dummy case content".getBytes())));
        computationServerStubs.stubGetParametersAny(PARAMETERS_JSON);
        String loadFlowParametersJson = "{\"uuid\":\"" + loadFlowParameters + "\"}";
        stubJsonGet("/v1/parameters/" + loadFlowParameters, loadFlowParametersJson);
        stubJsonGet(GROUP_MODIFICATIONS_URL, "[{\"filters\":[{\"id\":\"" + filterA + "\"}],\"loadFlowParametersId\":\"" + loadFlowParameters + "\"},"
                + "{\"modificationsInfos\":[{\"variations\":[{\"filters\":[{\"id\":\"" + filterB + "\"}]}]}]}]");
        stubJsonGet("/v1/filters/referenced-filter-uuids", "[\"" + filterC + "\"]");
        String filterAJson = "{\"id\":\"" + filterA + "\",\"type\":\"EXPERT\"}";
        String filterBJson = "{\"id\":\"" + filterB + "\",\"type\":\"IDENTIFIER_LIST\"}";
        String filterCJson = "{\"id\":\"" + filterC + "\",\"type\":\"IDENTIFIER_LIST\"}";
        stubJsonGet("/v1/filters/metadata", "[" + filterAJson + "," + filterBJson + "," + filterCJson + "]");
        Map<UUID, String> names = Map.of(filterA, "nameA", filterB, "nameB", filterC, "nameC", loadFlowParameters, "nameLF");
        wireMockStubs.directoryServer.stubGetElementNames(objectMapper.writeValueAsString(names));

        MvcResult result = mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, String> zipContents = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zipContents.put(entry.getName(), new String(zis.readAllBytes()));
            }
        }
        Set<JsonNode> expectedFilters = Set.of(
                objectMapper.readTree("{\"uuid\":\"" + filterA + "\",\"name\":\"nameA\",\"content\":" + filterAJson + "}"),
                objectMapper.readTree("{\"uuid\":\"" + filterB + "\",\"name\":\"nameB\",\"content\":" + filterBJson + "}"),
                objectMapper.readTree("{\"uuid\":\"" + filterC + "\",\"name\":\"nameC\",\"content\":" + filterCJson + "}"));
        assertEquals(expectedFilters, readJson(zipContents.get("networkModifications/filters.json")));
        assertEquals(Set.of(objectMapper.readTree("{\"uuid\":\"" + loadFlowParameters + "\",\"name\":\"nameLF\",\"content\":" + loadFlowParametersJson + "}")),
                readJson(zipContents.get("networkModifications/loadFlowParameters.json")));
        assertFalse(zipContents.containsKey("networkModifications/contingencyList.json"));

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/cases/" + CASE_UUID, false, Map.of(), 1);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
        computationServerStubs.verifyParametersGetAny(7);
        verifyGetGroupModifications();
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, SPREADSHEET_CONFIG_COLLECTION_URL, true, Map.of(), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/filters/referenced-filter-uuids", false, Map.of("ids", WireMock.matching(".*")), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/filters/metadata", false, Map.of("ids", WireMock.matching(".*")), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/elements/names", false, Map.of("ids", WireMock.matching(".*"), "strictMode", WireMock.equalTo("false")), 2);
    }

    @Test
    void testExportStudyWithSpreadsheetGlobalFilters() throws Exception {
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        ReflectionTestUtils.setField(caseService, "caseServerBaseUri", wireMockServer.baseUrl());
        filterService.setBaseUri(wireMockServer.baseUrl());
        UUID filterA = UUID.randomUUID();
        UUID filterB = UUID.randomUUID();
        UUID deletedFilter = UUID.randomUUID();
        // a collection with column filter, sort, node aliases, and global filters: one generic filter, one deleted generic filter and one without reference
        String spreadsheetConfigCollection = "{\"spreadsheetConfigs\":[{\"name\":\"Lines\",\"sheetType\":\"LINE\","
                + "\"columns\":[{\"name\":\"ID\",\"id\":\"id\",\"columnFilterInfos\":{\"filterDataType\":\"text\",\"filterType\":\"contains\",\"filterValue\":\"L1\"}}],"
                + "\"globalFilters\":[{\"uuid\":\"" + filterA + "\",\"filterType\":\"genericFilter\",\"label\":\"nameA\",\"deleted\":false},"
                + "{\"uuid\":\"" + deletedFilter + "\",\"filterType\":\"genericFilter\",\"label\":\"deleted\",\"deleted\":true},"
                + "{\"filterType\":\"country\",\"label\":\"FR\",\"deleted\":false}],"
                + "\"nodeAliases\":[\"N1\"],\"sortConfig\":{\"colId\":\"id\",\"sort\":\"asc\"}}],\"nodeAliases\":[\"N1\"]}";
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.OK.value());
        stubJsonGet(SPREADSHEET_CONFIG_COLLECTION_URL, spreadsheetConfigCollection);
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(WireMock.aResponse().withStatus(200).withHeader("Content-Type", "application/octet-stream").withBody("dummy case content".getBytes())));
        computationServerStubs.stubGetParametersAny(PARAMETERS_JSON);
        stubJsonGet(GROUP_MODIFICATIONS_URL, "[]");
        stubJsonGet("/v1/filters/referenced-filter-uuids", "[\"" + filterB + "\"]");
        String filterAJson = "{\"id\":\"" + filterA + "\",\"type\":\"EXPERT\"}";
        String filterBJson = "{\"id\":\"" + filterB + "\",\"type\":\"IDENTIFIER_LIST\"}";
        stubJsonGet("/v1/filters/metadata", "[" + filterAJson + "," + filterBJson + "]");
        wireMockStubs.directoryServer.stubGetElementNames(objectMapper.writeValueAsString(Map.of(filterA, "nameA", filterB, "nameB")));

        MvcResult result = mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, String> zipContents = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zipContents.put(entry.getName(), new String(zis.readAllBytes()));
            }
        }
        // the collection is exported as is: column filters, global filters, node aliases and sort
        assertEquals(spreadsheetConfigCollection, zipContents.get("spreadsheets/spreadsheetConfigCollection.json"));
        // the filter referenced by a global filter and the filter it references are exported, not the deleted one
        Set<JsonNode> expectedFilters = Set.of(
                objectMapper.readTree("{\"uuid\":\"" + filterA + "\",\"name\":\"nameA\",\"content\":" + filterAJson + "}"),
                objectMapper.readTree("{\"uuid\":\"" + filterB + "\",\"name\":\"nameB\",\"content\":" + filterBJson + "}"));
        assertEquals(expectedFilters, readJson(zipContents.get("spreadsheets/filters.json")));

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/cases/" + CASE_UUID, false, Map.of(), 1);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
        computationServerStubs.verifyParametersGetAny(6);
        verifyGetGroupModifications();
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, SPREADSHEET_CONFIG_COLLECTION_URL, true, Map.of(), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/filters/referenced-filter-uuids", false, Map.of("ids", WireMock.equalTo(filterA.toString())), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/filters/metadata", false, Map.of("ids", WireMock.matching(".*")), 1);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/elements/names", false, Map.of("ids", WireMock.matching(".*"), "strictMode", WireMock.equalTo("false")), 1);
    }

    @Test
    void testExportStudyWithoutSpreadsheetConfigCollection() throws Exception {
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        StudyEntity studyEntity = studyRepository.findById(studyUuid).orElseThrow();
        studyEntity.setSpreadsheetConfigCollectionUuid(null);
        studyRepository.save(studyEntity);
        ReflectionTestUtils.setField(caseService, "caseServerBaseUri", wireMockServer.baseUrl());
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.OK.value());
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(WireMock.aResponse().withStatus(200).withHeader("Content-Type", "application/octet-stream").withBody("dummy case content".getBytes())));
        computationServerStubs.stubGetParametersAny(PARAMETERS_JSON);
        stubJsonGet(GROUP_MODIFICATIONS_URL, "[]");

        MvcResult result = mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                .andExpect(status().isOk())
                .andReturn();

        Map<String, String> zipContents = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zipContents.put(entry.getName(), new String(zis.readAllBytes()));
            }
        }
        assertTrue(zipContents.keySet().stream().noneMatch(name -> name.startsWith("spreadsheets/")));
        assertNull(studyRepository.findById(studyUuid).orElseThrow().getSpreadsheetConfigCollectionUuid());

        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/cases/" + CASE_UUID, false, Map.of(), 1);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
        computationServerStubs.verifyParametersGetAny(6);
        verifyGetGroupModifications();
        wireMockStubs.verifySpreadsheetConfigDefault(0);
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, SPREADSHEET_CONFIG_COLLECTION_URL, true, Map.of(), 0);
    }

    private void stubJsonGet(String urlRegex, String body) {
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathMatching(urlRegex))
                .willReturn(WireMock.ok().withHeader("Content-Type", "application/json").withBody(body)));
    }

    private void verifyGetGroupModifications() {
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, GROUP_MODIFICATIONS_URL, true,
                Map.of("onlyStashed", WireMock.equalTo("false"), "onlyMetadata", WireMock.equalTo("false")), 1);
    }

    private Set<JsonNode> readJson(String json) throws IOException {
        Set<JsonNode> jsonNodes = new HashSet<>();
        objectMapper.readTree(json).forEach(jsonNodes::add);
        return jsonNodes;
    }

    @Test
    void testExportStudyFailNoPermission() throws Exception {
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.FORBIDDEN.value());

        mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Content-Disposition", nullValue()));
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
    }

    @Test
    void testExportStudyFailToDeleteTempZipFile() throws Exception {
        // Create a study
        UUID studyUuid = createStudyWithStubs("testUser", CASE_UUID);
        ReflectionTestUtils.setField(caseService, "caseServerBaseUri", wireMockServer.baseUrl());
        wireMockStubs.directoryServer.stubCheckPermission(List.of(studyUuid), null, "testUser", PermissionType.READ, false, HttpStatus.OK.value());
        stubJsonGet(SPREADSHEET_CONFIG_COLLECTION_URL, SPREADSHEET_CONFIG_COLLECTION_JSON);
        wireMockServer.stubFor(WireMock.get(WireMock.urlPathEqualTo("/v1/cases/" + CASE_UUID))
                .willReturn(WireMock.aResponse().withStatus(200).withHeader("Content-Type", "application/octet-stream")
                        .withBody("dummy case content".getBytes())));
        computationServerStubs.stubGetParametersAny(PARAMETERS_JSON);
        stubJsonGet(GROUP_MODIFICATIONS_URL, "[]");
        // Capture the real zip file path as it is matched, so the test can clean it up itself:
        // the service's own Files.deleteIfExists call on this path is mocked to fail below.
        AtomicReference<Path> capturedZipFile = new AtomicReference<>();
        ArgumentMatcher<Path> isStudyZipFile = path -> {
            boolean matches = path.getFileName().toString().startsWith("study-export-" + studyUuid)
                    && path.getFileName().toString().endsWith(".zip");
            if (matches) {
                capturedZipFile.set(path);
            }
            return matches;
        };
        try {
            try (MockedStatic<Files> mockedFiles = mockStatic(Files.class, CALLS_REAL_METHODS)) {
                mockedFiles.when(() -> Files.newInputStream(argThat(isStudyZipFile), eq(StandardOpenOption.DELETE_ON_CLOSE)))
                        .thenThrow(new IOException("Simulated failure opening exported zip stream"));
                mockedFiles.when(() -> Files.deleteIfExists(argThat(isStudyZipFile)))
                        .thenThrow(new IOException("Simulated failure deleting temp zip file"));

                mockMvc.perform(get("/v1/studies/{studyUuid}/export/{studyName}", studyUuid, "studyName").header(HEADER_USER_ID, "testUser"))
                        .andExpect(status().isInternalServerError())
                        .andExpect(header().string("Content-Disposition", nullValue()));
                assertNotNull(capturedZipFile.get(), "the mocked zip file path was never matched");
            }
        } finally {
            Path zipFile = capturedZipFile.get();
            if (zipFile != null) {
                Files.deleteIfExists(zipFile);
            }
        }
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, "/v1/cases/" + CASE_UUID, false, Map.of(), 1);
        wireMockStubs.directoryServer.verifyCheckPermission(List.of(studyUuid), null, PermissionType.READ, false);
        computationServerStubs.verifyParametersGetAny(6);
        verifyGetGroupModifications();
        WireMockUtilsCriteria.verifyGetRequest(wireMockServer, SPREADSHEET_CONFIG_COLLECTION_URL, true, Map.of(), 1);
    }
}
