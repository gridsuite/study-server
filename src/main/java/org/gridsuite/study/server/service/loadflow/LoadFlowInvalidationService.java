/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.loadflow;

import org.gridsuite.study.server.dto.InvalidateNodeTreeParameters;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeEntity;
import org.gridsuite.study.server.networkmodificationtree.entities.RootNetworkNodeInfoEntity;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.gridsuite.study.server.dto.ComputationType.LOAD_FLOW;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class LoadFlowInvalidationService {
    private final LoadFlowRestService loadFlowRestService;
    private final RootNetworkNodeInfoService rootNetworkNodeInfoService;
    private final NetworkModificationTreeService networkModificationTreeService;

    public LoadFlowInvalidationService(LoadFlowRestService loadFlowRestService,
                                       RootNetworkNodeInfoService rootNetworkNodeInfoService,
                                       NetworkModificationTreeService networkModificationTreeService) {
        this.loadFlowRestService = loadFlowRestService;
        this.rootNetworkNodeInfoService = rootNetworkNodeInfoService;
        this.networkModificationTreeService = networkModificationTreeService;
    }

    public void invalidateAllStudyLoadFlowStatus(UUID studyUuid) {
        invalidateSecurityNodeTreeWithLoadFlowResults(studyUuid);
        loadFlowRestService.invalidateLoadFlowStatus(rootNetworkNodeInfoService.getComputationResultUuids(studyUuid, LOAD_FLOW));
    }

    private void invalidateSecurityNodeTreeWithLoadFlowResults(UUID studyUuid) {
        Map<UUID, List<RootNetworkNodeInfoEntity>> rootNetworkNodeInfosWithLoadFlowByRootNetwork = rootNetworkNodeInfoService
            .getAllByStudyUuidWithLoadFlowResultsNotNull(studyUuid).stream()
            .collect(Collectors.groupingBy(rootNetworkNodeInfoEntity -> rootNetworkNodeInfoEntity.getRootNetwork().getId()));

        rootNetworkNodeInfosWithLoadFlowByRootNetwork.forEach((rootNetworkUuid, rootNetworkNodeInfoEntities) -> {
            Set<NodeEntity> nodesToInvalidate = rootNetworkNodeInfoEntities.stream()
                .map(rootNetworkNodeInfoEntity -> rootNetworkNodeInfoEntity.getNodeInfo().getNode())
                .collect(Collectors.toSet());
            // since invalidateNodeTree is costly, keep only the highest nodes: they invalidate all their children
            getHighestNodes(nodesToInvalidate).forEach(node -> networkModificationTreeService.invalidateNodeTree(
                studyUuid, node.getIdNode(), rootNetworkUuid, InvalidateNodeTreeParameters.ALL, false));
        });
    }

    static Set<NodeEntity> getHighestNodes(Set<NodeEntity> nodes) {
        Set<NodeEntity> highestNodes = new HashSet<>(nodes);
        nodes.forEach(node -> {
            NodeEntity currentNode = node.getParentNode();
            while (currentNode != null) {
                if (nodes.contains(currentNode)) {
                    highestNodes.remove(node);
                    break;
                }
                currentNode = currentNode.getParentNode();
            }
        });
        return highestNodes;
    }
}
