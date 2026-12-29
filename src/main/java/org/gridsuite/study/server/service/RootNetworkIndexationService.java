/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.gridsuite.study.server.dto.BasicRootNetworkInfos;
import org.gridsuite.study.server.dto.RootNetworkIndexationStatus;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.StudyEntity;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class RootNetworkIndexationService {
    private final StudyRepository studyRepository;
    private final RootNetworkRepository rootNetworkRepository;
    private final RootNetworkService rootNetworkService;
    private final NetworkConversionService networkConversionService;
    private final NotificationService notificationService;

    public RootNetworkIndexationService(StudyRepository studyRepository,
                                        RootNetworkRepository rootNetworkRepository,
                                        RootNetworkService rootNetworkService,
                                        NetworkConversionService networkConversionService,
                                        NotificationService notificationService) {
        this.studyRepository = studyRepository;
        this.rootNetworkRepository = rootNetworkRepository;
        this.rootNetworkService = rootNetworkService;
        this.networkConversionService = networkConversionService;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<BasicRootNetworkInfos> getExistingBasicRootNetworkInfos(UUID studyUuid) {
        return rootNetworkService.getStudyRootNetworks(studyUuid).stream()
            .map(RootNetworkEntity::toBasicDto)
            .toList();
    }

    @Transactional
    public RootNetworkIndexationStatus getRootNetworkIndexationStatus(UUID studyUuid, UUID rootNetworkUuid) {
        StudyEntity study = getStudy(studyUuid);
        RootNetworkEntity rootNetwork = getRootNetwork(rootNetworkUuid);
        if (rootNetwork.getIndexationStatus() == RootNetworkIndexationStatus.INDEXED
            && !networkConversionService.checkStudyIndexationStatus(rootNetwork.getNetworkUuid())) {
            updateRootNetworkIndexationStatus(study, rootNetwork, RootNetworkIndexationStatus.NOT_INDEXED);
        }
        return rootNetwork.getIndexationStatus();
    }

    @Transactional
    public StudyEntity updateRootNetworkIndexationStatus(UUID studyUuid, UUID rootNetworkUuid, RootNetworkIndexationStatus indexationStatus) {
        return updateRootNetworkIndexationStatus(getStudy(studyUuid), getRootNetwork(rootNetworkUuid), indexationStatus);
    }

    @Transactional
    public void reindexRootNetwork(UUID studyUuid, UUID rootNetworkUuid) {
        rootNetworkService.reindexRootNetwork(getStudy(studyUuid), rootNetworkUuid);
    }

    private StudyEntity updateRootNetworkIndexationStatus(StudyEntity studyEntity,
                                                          RootNetworkEntity rootNetworkEntity,
                                                          RootNetworkIndexationStatus indexationStatus) {
        rootNetworkEntity.setIndexationStatus(indexationStatus);
        notificationService.emitRootNetworkIndexationStatusChanged(studyEntity.getId(), rootNetworkEntity.getId(), indexationStatus);
        return studyEntity;
    }

    private StudyEntity getStudy(UUID studyUuid) {
        return studyRepository.findById(studyUuid).orElseThrow(() -> new StudyException(NOT_FOUND, "Study not found"));
    }

    private RootNetworkEntity getRootNetwork(UUID rootNetworkUuid) {
        return rootNetworkRepository.findById(rootNetworkUuid).orElseThrow(() -> new StudyException(NOT_FOUND, "Root network not found"));
    }
}
