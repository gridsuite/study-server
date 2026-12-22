/**
 * Copyright (c) 2020, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.repository;

import jakarta.persistence.*;
import lombok.*;
import java.util.List;
import java.util.UUID;

/**
 * @author Slimane Amar <slimane.amar at rte-france.com>
 * @author Chamseddine Benhamed <chamseddine.benhamed at rte-france.com>
 */
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Entity
@Table(name = "StudyCreationRequest")
public class StudyCreationRequestEntity implements BasicStudyEntity {

    public StudyCreationRequestEntity(UUID id, String firstRootNetworkName) {
        this(id, firstRootNetworkName, null, null);
    }

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "firstRootNetworkName")
    private String firstRootNetworkName;

    @Column(name = "loadflow_parameters_uuid")
    private UUID loadflowParametersUuid;

    @ElementCollection
    @CollectionTable(name = "study_creation_request_modification_infos", joinColumns =
        @JoinColumn(name = "study_creation_request_id", foreignKey = @ForeignKey(name = "study_creation_request_modification_infos_fk")))
    @OrderColumn(name = "modification_order")
    private List<ModificationEmbeddable> modificationInfos;
}
