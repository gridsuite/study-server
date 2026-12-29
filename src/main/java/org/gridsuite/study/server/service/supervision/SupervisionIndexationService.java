/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.supervision;

import org.gridsuite.study.server.dto.CreatedStudyBasicInfos;
import org.gridsuite.study.server.dto.RootNetworkIndexationStatus;
import org.gridsuite.study.server.dto.elasticsearch.EquipmentInfos;
import org.gridsuite.study.server.dto.elasticsearch.TombstonedEquipmentInfos;
import org.gridsuite.study.server.elasticsearch.EquipmentInfosService;
import org.gridsuite.study.server.elasticsearch.StudyInfosService;
import org.gridsuite.study.server.repository.StudyRepository;
import org.gridsuite.study.server.service.RootNetworkIndexationService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
@MainService
public class SupervisionIndexationService {
    private final EquipmentInfosService equipmentInfosService;
    private final StudyInfosService studyInfosService;
    private final StudyRepository studyRepository;
    private final RootNetworkService rootNetworkService;
    private final RootNetworkIndexationService rootNetworkIndexationService;
    private final ElasticsearchOperations elasticsearchOperations;

    public SupervisionIndexationService(EquipmentInfosService equipmentInfosService,
                                        StudyInfosService studyInfosService,
                                        StudyRepository studyRepository,
                                        RootNetworkService rootNetworkService,
                                        RootNetworkIndexationService rootNetworkIndexationService,
                                        ElasticsearchOperations elasticsearchOperations) {
        this.equipmentInfosService = equipmentInfosService;
        this.studyInfosService = studyInfosService;
        this.studyRepository = studyRepository;
        this.rootNetworkService = rootNetworkService;
        this.rootNetworkIndexationService = rootNetworkIndexationService;
        this.elasticsearchOperations = elasticsearchOperations;
    }

    public String getElasticsearchHost() {
        return equipmentInfosService.getElasticsearchHost();
    }

    public String getStudyIndexName() {
        return equipmentInfosService.getStudyIndexName();
    }

    public String getEquipmentsIndexName() {
        return equipmentInfosService.getEquipmentsIndexName();
    }

    public String getTombstonedEquipmentsIndexName() {
        return equipmentInfosService.getTombstonedEquipmentsIndexName();
    }

    public long getIndexedStudiesCount() {
        return studyInfosService.getStudyInfosCount();
    }

    public long getIndexedEquipmentsCount() {
        return equipmentInfosService.getEquipmentInfosCount();
    }

    public long getIndexedTombstonedEquipmentsCount() {
        return equipmentInfosService.getTombstonedEquipmentInfosCount();
    }

    public List<UUID> getOrphanIndexedEquipments() {
        return equipmentInfosService.getOrphanEquipmentInfosNetworkUuids(rootNetworkService.getAllNetworkUuids());
    }

    public void deleteNetworkUuidIndexedEquipmentsAndTombstoned(UUID networkUuid) {
        equipmentInfosService.deleteEquipmentIndexes(networkUuid);
    }

    @Transactional
    public void recreateStudyIndices() {
        recreateIndex(CreatedStudyBasicInfos.class);
        recreateIndex(EquipmentInfos.class);
        recreateIndex(TombstonedEquipmentInfos.class);

        studyRepository.findAll().forEach(study ->
            rootNetworkIndexationService.getExistingBasicRootNetworkInfos(study.getId()).forEach(rootNetwork ->
                rootNetworkIndexationService.updateRootNetworkIndexationStatus(
                    study.getId(), rootNetwork.rootNetworkUuid(), RootNetworkIndexationStatus.NOT_INDEXED)));
    }

    public void reindexStudy(UUID studyUuid) {
        rootNetworkIndexationService.getExistingBasicRootNetworkInfos(studyUuid).forEach(rootNetwork ->
            rootNetworkIndexationService.reindexRootNetwork(studyUuid, rootNetwork.rootNetworkUuid()));
    }

    private void recreateIndex(Class<?> indexClass) {
        IndexOperations indexOperations = elasticsearchOperations.indexOps(indexClass);
        boolean isDeleted = indexOperations.delete();
        if (!isDeleted) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                "Failed to delete ElasticSearch index for: " + indexClass.getSimpleName());
        }

        boolean isCreated = indexOperations.createWithMapping();
        if (!isCreated) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                "Failed to create ElasticSearch index for: " + indexClass.getSimpleName());
        }
    }
}
