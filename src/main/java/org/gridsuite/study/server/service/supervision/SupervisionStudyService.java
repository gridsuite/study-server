/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.supervision;

import org.gridsuite.study.server.dto.NetworkInfos;
import org.gridsuite.study.server.dto.RootNetworkInfos;
import org.gridsuite.study.server.dto.supervision.SupervisionStudyInfos;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.networkmodificationtree.entities.NetworkModificationNodeInfoEntity;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.gridsuite.study.server.service.networkmodification.NetworkModificationRestService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;
import static org.gridsuite.study.server.service.supervision.SupervisionConstants.SUPERVISION_USER;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
@MainService
public class SupervisionStudyService {
    private static final Logger LOGGER = LoggerFactory.getLogger(SupervisionStudyService.class);

    private final StudyRepository studyRepository;
    private final RootNetworkService rootNetworkService;
    private final NetworkModificationTreeService networkModificationTreeService;
    private final NetworkModificationRestService networkModificationRestService;

    public SupervisionStudyService(StudyRepository studyRepository,
                                   RootNetworkService rootNetworkService,
                                   NetworkModificationTreeService networkModificationTreeService,
                                   NetworkModificationRestService networkModificationRestService) {
        this.studyRepository = studyRepository;
        this.rootNetworkService = rootNetworkService;
        this.networkModificationTreeService = networkModificationTreeService;
        this.networkModificationRestService = networkModificationRestService;
    }

    @Transactional(readOnly = true)
    public List<SupervisionStudyInfos> getSupervisionStudiesInfos() {
        return studyRepository.findAll().stream()
            .map(SupervisionStudyService::toSupervisionStudyInfosDto)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<UUID> getAllRootNetworksUuids() {
        return rootNetworkService.getAllRootNetworkUuids();
    }

    public void deleteRootNetwork(UUID rootNetworkUuid) {
        rootNetworkService.deleteRootNetwork(rootNetworkUuid);
    }

    @Transactional
    public void unbuildAllNodes(UUID studyUuid) {
        long startTime = System.nanoTime();
        networkModificationTreeService.doUnbuildNodeTree(
            studyUuid,
            networkModificationTreeService.getStudyRootNodeUuid(studyUuid),
            false,
            SUPERVISION_USER);
        LOGGER.trace("Nodes builds deletion for study {} in : {} seconds", studyUuid, TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startTime));
    }

    public void recreateNetworkModificationSharingLinks(UUID studyUuid, String userId) {
        if (!studyRepository.existsById(studyUuid)) {
            throw new StudyException(NOT_FOUND, "Study not found");
        }
        List<UUID> modificationGroupUuids = networkModificationTreeService.getAllNetworkModificationNodeInfos(studyUuid, false)
            .stream()
            .map(NetworkModificationNodeInfoEntity::getModificationGroupUuid)
            .toList();
        networkModificationRestService.createSharingLinks(modificationGroupUuids, true, userId);
    }

    @Transactional(readOnly = true)
    public List<UUID> getLoadedStudyUuids(List<UUID> studyUuids) {
        return rootNetworkService.getLoadedStudyIds(studyUuids);
    }

    private static SupervisionStudyInfos toSupervisionStudyInfosDto(StudyEntity entity) {
        return SupervisionStudyInfos.builder()
            .id(entity.getId())
            .rootNetworkInfos(entity.getRootNetworks().stream()
                .map(rootNetworkEntity -> RootNetworkInfos.builder()
                    .id(rootNetworkEntity.getId())
                    .networkInfos(new NetworkInfos(rootNetworkEntity.getNetworkUuid(), rootNetworkEntity.getNetworkId()))
                    .build())
                .toList())
            .caseUuids(entity.getRootNetworks().stream().map(RootNetworkEntity::getCaseUuid).toList())
            .build();
    }
}
