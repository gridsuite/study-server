/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.dto.UserProfileInfos;
import org.gridsuite.study.server.repository.StudyEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @author David BRAQUART <david.braquart at rte-france.com>
 */
@Service
public class StudyConfigService {
    private static final Logger LOGGER = LoggerFactory.getLogger(StudyConfigService.class);

    private final StudyConfigRestService studyConfigRestService;

    public StudyConfigService(StudyConfigRestService studyConfigRestService) {
        this.studyConfigRestService = studyConfigRestService;
    }

    public void updateNetworkVisualizationParameters(UUID parametersUuid, String parameters) {
        studyConfigRestService.updateNetworkVisualizationParameters(parametersUuid, parameters);
    }

    public UUID duplicateNetworkVisualizationParameters(UUID sourceParametersUuid) {
        return studyConfigRestService.duplicateNetworkVisualizationParameters(sourceParametersUuid);
    }

    public String getNetworkVisualizationParameters(UUID parametersUuid) {
        return studyConfigRestService.getNetworkVisualizationParameters(parametersUuid);
    }

    public UUID getNetworkVisualizationParametersUuidOrElseCreateDefaults(StudyEntity studyEntity) {
        if (studyEntity.getNetworkVisualizationParametersUuid() == null) {
            studyEntity.setNetworkVisualizationParametersUuid(createDefaultNetworkVisualizationParameters());
        }
        return studyEntity.getNetworkVisualizationParametersUuid();
    }

    public void deleteNetworkVisualizationParameters(UUID uuid) {
        studyConfigRestService.deleteNetworkVisualizationParameters(uuid);
    }

    public UUID createDefaultNetworkVisualizationParameters() {
        return studyConfigRestService.createDefaultNetworkVisualizationParameters();
    }

    public UUID createNetworkVisualizationParameters(String parameters) {
        return studyConfigRestService.createNetworkVisualizationParameters(parameters);
    }

    // Spreadsheet Config Collection
    public UUID duplicateSpreadsheetConfigCollection(UUID sourceUuid) {
        return studyConfigRestService.duplicateSpreadsheetConfigCollection(sourceUuid);
    }

    public String getSpreadsheetConfigCollection(UUID uuid) {
        return studyConfigRestService.getSpreadsheetConfigCollection(uuid);
    }

    public UUID getSpreadsheetConfigCollectionUuidOrElseCreateDefaults(StudyEntity studyEntity) {
        if (studyEntity.getSpreadsheetConfigCollectionUuid() == null) {
            studyEntity.setSpreadsheetConfigCollectionUuid(createDefaultSpreadsheetConfigCollection());
        }
        return studyEntity.getSpreadsheetConfigCollectionUuid();
    }

    public void deleteSpreadsheetConfigCollection(UUID uuid) {
        studyConfigRestService.deleteSpreadsheetConfigCollection(uuid);
    }

    public UUID createDefaultSpreadsheetConfigCollection() {
        return studyConfigRestService.createDefaultSpreadsheetConfigCollection();
    }

    public UUID createSpreadsheetConfigCollection(String configCollection) {
        return studyConfigRestService.createSpreadsheetConfigCollection(configCollection);
    }

    public void updateSpreadsheetConfigCollection(UUID collectionUuid, String configCollection) {
        studyConfigRestService.updateSpreadsheetConfigCollection(collectionUuid, configCollection);
    }

    public void appendSpreadsheetConfigCollection(UUID targetCollectionUuid, UUID sourceCollectionUuid) {
        studyConfigRestService.appendSpreadsheetConfigCollection(targetCollectionUuid, sourceCollectionUuid);
    }

    public UUID addSpreadsheetConfigToCollection(UUID collectionUuid, String configurationDto) {
        return studyConfigRestService.addSpreadsheetConfigToCollection(collectionUuid, configurationDto);
    }

    public void removeSpreadsheetConfigFromCollection(UUID collectionUuid, UUID configUuid) {
        studyConfigRestService.removeSpreadsheetConfigFromCollection(collectionUuid, configUuid);
    }

    public void reorderSpreadsheetConfigs(UUID collectionUuid, List<UUID> newOrder) {
        studyConfigRestService.reorderSpreadsheetConfigs(collectionUuid, newOrder);
    }

    public void reorderColumns(UUID configUuid, List<UUID> columnOrder) {
        studyConfigRestService.reorderColumns(configUuid, columnOrder);
    }

    public void updateColumnsStates(UUID configUuid, String columnStateUpdates) {
        studyConfigRestService.updateColumnsStates(configUuid, columnStateUpdates);
    }

    public UUID createColumn(UUID configUuid, String columnInfos) {
        return studyConfigRestService.createColumn(configUuid, columnInfos);
    }

    public void updateColumn(UUID configUuid, UUID columnUuid, String columnInfos) {
        studyConfigRestService.updateColumn(configUuid, columnUuid, columnInfos);
    }

    public void deleteColumn(UUID configUuid, UUID columnUuid) {
        studyConfigRestService.deleteColumn(configUuid, columnUuid);
    }

    public void duplicateColumn(UUID configUuid, UUID columnUuid) {
        studyConfigRestService.duplicateColumn(configUuid, columnUuid);
    }

    public String getSpreadsheetConfig(UUID configUuid) {
        Objects.requireNonNull(configUuid);
        String path = UriComponentsBuilder.fromPath(DELIMITER + STUDY_CONFIG_API_VERSION + SPREADSHEET_CONFIG_WITH_ID_URI)
            .buildAndExpand(configUuid).toUriString();
        return restClient.get().uri(studyConfigServerBaseUri + path)
            .retrieve().body(String.class);
    }

    public void renameSpreadsheetConfig(UUID configUuid, String newName) {
        studyConfigRestService.renameSpreadsheetConfig(configUuid, newName);
    }

    public void updateSpreadsheetConfigSort(UUID configUuid, String sortConfig) {
        studyConfigRestService.updateSpreadsheetConfigSort(configUuid, sortConfig);
    }

    public void updateSpreadsheetConfig(UUID configUuid, String spreadsheetConfigInfos) {
        studyConfigRestService.updateSpreadsheetConfig(configUuid, spreadsheetConfigInfos);
    }

    public void setGlobalFilters(UUID configUuid, String globalFilters) {
        studyConfigRestService.setGlobalFilters(configUuid, globalFilters);
    }

    public void resetFilters(UUID configUuid) {
        studyConfigRestService.resetFilters(configUuid);
    }

    // Workspaces Config
    public UUID createWorkspacesConfigFromWorkspaces(List<UUID> workspaceIds) {
        return studyConfigRestService.createWorkspacesConfigFromWorkspaces(workspaceIds);
    }

    public void deleteWorkspacesConfig(UUID uuid) {
        studyConfigRestService.deleteWorkspacesConfig(uuid);
    }

    public UUID duplicateWorkspacesConfig(UUID sourceUuid) {
        return studyConfigRestService.duplicateWorkspacesConfig(sourceUuid);
    }

    // Workspace methods
    public String getWorkspaces(UUID configId) {
        return studyConfigRestService.getWorkspaces(configId);
    }

    public String getWorkspace(UUID configId, UUID workspaceId) {
        return studyConfigRestService.getWorkspace(configId, workspaceId);
    }

    public void renameWorkspace(UUID configId, UUID workspaceId, String name) {
        studyConfigRestService.renameWorkspace(configId, workspaceId, name);
    }

    public void replaceWorkspace(UUID workspaceId, UUID sourceWorkspaceId) {
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(sourceWorkspaceId);
        String path = UriComponentsBuilder.fromPath(DELIMITER + STUDY_CONFIG_API_VERSION + WORKSPACES_URI + "/{workspaceId}/replace")
                .queryParam("duplicateFrom", sourceWorkspaceId)
                .buildAndExpand(workspaceId).toUriString();
        restClient.put().uri(studyConfigServerBaseUri + path)
            .retrieve().toBodilessEntity();
    }

    public String getWorkspacePanels(UUID configId, UUID workspaceId, List<String> panelIds) {
        return studyConfigRestService.getWorkspacePanels(configId, workspaceId, panelIds);
    }

    public String createOrUpdateWorkspacePanels(UUID configId, UUID workspaceId, String panelsDto) {
        return studyConfigRestService.createOrUpdateWorkspacePanels(configId, workspaceId, panelsDto);
    }

    public List<UUID> deleteWorkspacePanels(UUID configId, UUID workspaceId, String panelIds) {
        return studyConfigRestService.deleteWorkspacePanels(configId, workspaceId, panelIds);
    }

    public UUID saveWorkspacePanelNadConfig(UUID configId, UUID workspaceId, UUID panelId, Map<String, Object> nadConfigData) {
        return studyConfigRestService.saveWorkspacePanelNadConfig(configId, workspaceId, panelId, nadConfigData);
    }

    public String getComputationResultGlobalFilters(UUID computationResultFiltersId, String computationType) {
        return studyConfigRestService.getComputationResultGlobalFilters(computationResultFiltersId, computationType);
    }

    public String getComputationResultColumnFilters(UUID computationResultFiltersId, String computationType, String computationSubType) {
        return studyConfigRestService.getComputationResultColumnFilters(computationResultFiltersId, computationType, computationSubType);
    }

    public void setGlobalFiltersForComputationResult(UUID computationResultFiltersUuid, String computationType, String globalFilters) {
        studyConfigRestService.setGlobalFiltersForComputationResult(computationResultFiltersUuid, computationType, globalFilters);
    }

    public void updateColumns(UUID computationResultFiltersId, String computationType, String computationSubType, String columnInfos) {
        studyConfigRestService.updateColumns(computationResultFiltersId, computationType, computationSubType, columnInfos);
    }

    public void resetComputationResultFilters(UUID computationResultFiltersId, String computationType, String computationSubType) {
        studyConfigRestService.resetComputationResultFilters(computationResultFiltersId, computationType, computationSubType);
    }

    public UUID createComputationResultsFiltersId() {
        return studyConfigRestService.createComputationResultsFiltersId();
    }

    public UUID createDefaultNetworkVisualizationParameters(String userId, UserProfileInfos userProfileInfos) {
        if (userProfileInfos != null && userProfileInfos.getNetworkVisualizationParameterId() != null) {
            // try to access/duplicate the user profile network visualization parameters
            try {
                return duplicateNetworkVisualizationParameters(userProfileInfos.getNetworkVisualizationParameterId());
            } catch (Exception e) {
                LOGGER.error(String.format("Could not duplicate network visualization parameters with id '%s' from user/profile '%s/%s'. Using default parameters",
                        userProfileInfos.getNetworkVisualizationParameterId(), userId, userProfileInfos.getName()), e);
            }
        }
        try {
            return createDefaultNetworkVisualizationParameters();
        } catch (final Exception e) {
            // TODO try to report a log in Root subreporter ?
            LOGGER.error("Error while creating network visualization default parameters", e);
            return null;
        }
    }

    public UUID createDefaultSpreadsheetConfigCollection(String userId, UserProfileInfos userProfileInfos) {
        if (userProfileInfos != null && userProfileInfos.getSpreadsheetConfigCollectionId() != null) {
            try {
                return duplicateSpreadsheetConfigCollection(userProfileInfos.getSpreadsheetConfigCollectionId());
            } catch (Exception e) {
                LOGGER.error(String.format("Could not duplicate spreadsheet config collection with id '%s' from user/profile '%s/%s'. Using default spreadsheet config collection",
                        userProfileInfos.getSpreadsheetConfigCollectionId(), userId, userProfileInfos.getName()), e);
            }
        }
        try {
            return createDefaultSpreadsheetConfigCollection();
        } catch (final Exception e) {
            LOGGER.error("Error while creating default spreadsheet config collection", e);
            return null;
        }
    }
}
