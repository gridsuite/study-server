/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.dto.UserProfileInfos;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;

/**
 * @author Ayoub Labidi <ayoub.labidi at rte-france.com>
 */
@Service
public class WorkspaceService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WorkspaceService.class);
    private static final String STUDY_NOT_FOUND_MESSAGE = "Study %s not found";

    private final StudyRepository studyRepository;
    private final StudyConfigService studyConfigService;
    private final SingleLineDiagramService singleLineDiagramService;
    private final NotificationService notificationService;

    public WorkspaceService(StudyRepository studyRepository,
                           StudyConfigService studyConfigService,
                           SingleLineDiagramService singleLineDiagramService,
                           NotificationService notificationService) {
        this.studyRepository = studyRepository;
        this.studyConfigService = studyConfigService;
        this.singleLineDiagramService = singleLineDiagramService;
        this.notificationService = notificationService;
    }

    private StudyEntity getStudy(UUID studyUuid) {
        return studyRepository.findById(studyUuid)
            .orElseThrow(() -> new StudyException(NOT_FOUND, String.format(STUDY_NOT_FOUND_MESSAGE, studyUuid)));
    }

    private UUID getWorkspacesConfigUuidOrElseCreateDefaults(StudyEntity studyEntity) {
        if (studyEntity.getWorkspacesConfigUuid() == null) {
            studyEntity.setWorkspacesConfigUuid(studyConfigService.createWorkspacesConfigFromWorkspaces(List.of()));
        }
        return studyEntity.getWorkspacesConfigUuid();
    }

    @Transactional
    public String getWorkspaces(UUID studyUuid) {
        StudyEntity studyEntity = getStudy(studyUuid);
        UUID workspacesConfigUuid = getWorkspacesConfigUuidOrElseCreateDefaults(studyEntity);
        return studyConfigService.getWorkspaces(workspacesConfigUuid);
    }

    public String getWorkspace(UUID studyUuid, UUID workspaceId) {
        StudyEntity studyEntity = getStudy(studyUuid);
        return studyConfigService.getWorkspace(studyEntity.getWorkspacesConfigUuid(), workspaceId);
    }

    @Transactional
    public void renameWorkspace(UUID studyUuid, UUID workspaceId, String name, String clientId) {
        StudyEntity studyEntity = getStudy(studyUuid);
        studyConfigService.renameWorkspace(studyEntity.getWorkspacesConfigUuid(), workspaceId, name);
        notificationService.emitWorkspaceUpdated(studyUuid, workspaceId, clientId);
    }

    @Transactional
    public void replaceWorkspace(UUID studyUuid, UUID workspaceId, UUID sourceWorkspaceId, String clientId) {
        getWorkspace(studyUuid, workspaceId);
        studyConfigService.replaceWorkspace(workspaceId, sourceWorkspaceId);
        notificationService.emitWorkspaceUpdated(studyUuid, workspaceId, clientId);
    }

    public String getWorkspacePanels(UUID studyUuid, UUID workspaceId, List<String> panelIds) {
        StudyEntity studyEntity = getStudy(studyUuid);
        return studyConfigService.getWorkspacePanels(studyEntity.getWorkspacesConfigUuid(), workspaceId, panelIds);
    }

    @Transactional
    public void createOrUpdateWorkspacePanels(UUID studyUuid, UUID workspaceId, String panelsDto, String clientId) {
        StudyEntity studyEntity = getStudy(studyUuid);
        String panelIds = studyConfigService.createOrUpdateWorkspacePanels(studyEntity.getWorkspacesConfigUuid(), workspaceId, panelsDto);
        notificationService.emitWorkspacePanelsUpdated(studyUuid, workspaceId, panelIds, clientId);
    }

    @Transactional
    public void deleteWorkspacePanels(UUID studyUuid, UUID workspaceId, String panelIds, String clientId) {
        StudyEntity studyEntity = getStudy(studyUuid);
        studyConfigService.deleteWorkspacePanels(
            studyEntity.getWorkspacesConfigUuid(),
            workspaceId,
            panelIds
        );
        String notificationPayload = (panelIds != null) ? panelIds : "[]";
        notificationService.emitWorkspacePanelsDeleted(studyUuid, workspaceId, notificationPayload, clientId);
    }

    public String getNadConfig(UUID nadConfigUuid) {
        return singleLineDiagramService.getNadConfig(nadConfigUuid);
    }

    public void saveNadConfig(UUID studyUuid, UUID nadConfigUuid, String nadConfig, String clientId) {
        singleLineDiagramService.updateNadConfig(nadConfigUuid, nadConfig);
        notificationService.emitWorkspaceNadConfigUpdated(studyUuid, nadConfigUuid, clientId);
    }

    @SuppressWarnings("checkstyle:LambdaBodyLength")
    UUID createWorkspacesConfig(UserProfileInfos userProfileInfos) {
        try {
            List<UUID> workspaceIds = new ArrayList<>();
            if (userProfileInfos != null && userProfileInfos.getWorkspaceId() != null) {
                // Create config with profile workspace as first, and two empty workspaces
                workspaceIds.add(userProfileInfos.getWorkspaceId());
                workspaceIds.add(null);
                workspaceIds.add(null);
            }
            return studyConfigService.createWorkspacesConfigFromWorkspaces(workspaceIds);
        } catch (final Exception e) {
            LOGGER.error("Error while creating workspace collection", e);
            return null;
        }
    }

}
