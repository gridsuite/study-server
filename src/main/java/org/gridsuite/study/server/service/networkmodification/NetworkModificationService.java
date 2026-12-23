/*
  Copyright (c) 2026, RTE (http://www.rte-france.com)
  This Source Code Form is subject to the terms of the Mozilla Public
  License, v. 2.0. If a copy of the MPL was not distributed with this
  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.networkmodification;

import lombok.NonNull;
import org.gridsuite.study.server.dto.InvalidateNodeTreeParameters;
import org.gridsuite.study.server.dto.ModificationReference;
import org.gridsuite.study.server.dto.ReferenceAttributes;
import org.gridsuite.study.server.dto.modification.ModificationApplicationContext;
import org.gridsuite.study.server.dto.modification.ModificationInfo;
import org.gridsuite.study.server.dto.modification.ModificationMoveInfos;
import org.gridsuite.study.server.dto.modification.NetworkModificationResult;
import org.gridsuite.study.server.dto.modification.NetworkModificationsResult;
import org.gridsuite.study.server.dto.networkexport.PermissionType;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.networkmodificationtree.dto.NodeBuildStatus;
import org.gridsuite.study.server.networkmodificationtree.entities.NodeEntity;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.gridsuite.study.server.repository.rootnetwork.RootNetworkEntity;
import org.gridsuite.study.server.service.DirectoryService;
import org.gridsuite.study.server.service.NetworkModificationTreeService;
import org.gridsuite.study.server.service.RootNetworkNodeInfoService;
import org.gridsuite.study.server.service.RootNetworkService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_ALLOWED;
import static org.gridsuite.study.server.error.StudyBusinessErrorCode.NOT_FOUND;
import static org.gridsuite.study.server.nodeactivity.NodeActivityType.UNSHARE_MODIFICATIONS;

/**
 * @author Slimane amar <slimane.amar at rte-france.com>
 */
@Service
@MainService
public class NetworkModificationService {
    private final NetworkModificationTreeService networkModificationTreeService;
    private final RootNetworkService rootNetworkService;
    private final RootNetworkNodeInfoService rootNetworkNodeInfoService;
    private final NetworkModificationRestService networkModificationRestService;
    private final NotificationService notificationService;
    private final DirectoryService directoryService;
    private final NodeActivityRunnerService nodeActivityRunnerService;

    public NetworkModificationService(NetworkModificationTreeService networkModificationTreeService,
                                      RootNetworkService rootNetworkService,
                                      RootNetworkNodeInfoService rootNetworkNodeInfoService,
                                      NetworkModificationRestService networkModificationRestService,
                                      NotificationService notificationService,
                                      DirectoryService directoryService,
                                      NodeActivityRunnerService nodeActivityRunnerService) {
        this.networkModificationTreeService = networkModificationTreeService;
        this.rootNetworkService = rootNetworkService;
        this.rootNetworkNodeInfoService = rootNetworkNodeInfoService;
        this.networkModificationRestService = networkModificationRestService;
        this.notificationService = notificationService;
        this.directoryService = directoryService;
        this.nodeActivityRunnerService = nodeActivityRunnerService;
    }

    public void updateNetworkModificationNameAndDescription(UUID studyUuid, UUID nodeUuid, UUID networkModificationUuid, String metadata, String userId) {
        networkModificationRestService.updateNetworkModificationNameAndDescription(networkModificationUuid, metadata, userId);
        notificationService.emitModificationsUpdated(studyUuid, nodeUuid, List.of(networkModificationUuid));
    }

    @Transactional
    public void initializeStudyModifications(UUID studyUuid, List<ModificationInfo> modificationInfos, String userId) {
        if (modificationInfos.isEmpty()) {
            return;
        }
        UUID rootNodeUuid = networkModificationTreeService.getStudyRootNodeUuid(studyUuid);
        UUID nodeUuid = networkModificationTreeService.getChildren(rootNodeUuid).get(0).getIdNode();
        UUID modificationGroupUuid = networkModificationTreeService.getModificationGroupUuid(nodeUuid);
        List<RootNetworkEntity> rootNetworks = rootNetworkService.getStudyRootNetworks(studyUuid);
        List<ModificationApplicationContext> contexts = rootNetworks.stream()
            .map(rootNetwork -> rootNetworkNodeInfoService.getNetworkModificationApplicationContext(
                rootNetwork.getId(), nodeUuid, rootNetwork.getNetworkUuid()))
            .toList();
        NetworkModificationsResult result = networkModificationRestService.duplicateModifications(
            modificationGroupUuid, Pair.of(modificationInfos.stream().map(ModificationInfo::modificationUuid).toList(), contexts), userId);
        if (result == null || result.modificationUuids() == null) {
            return;
        }
        if (result.modificationUuids().size() != modificationInfos.size()) {
            throw new StudyException(NOT_FOUND, "Some source modifications were not copied");
        }
        directoryService.createSharingLinks(networkModificationRestService.getChildrenModificationsReferences(result.modificationUuids()), studyUuid, nodeUuid, userId);

        for (int i = 0; i < modificationInfos.size(); i++) {
            ModificationInfo info = modificationInfos.get(i);
            UUID copiedModificationUuid = result.modificationUuids().get(i);
            networkModificationRestService.updateNetworkModificationDescription(copiedModificationUuid, info.description(), userId);
            networkModificationRestService.updateModificationsActivation(List.of(copiedModificationUuid), info.active(), userId);
        }
        networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid);
    }

    @Transactional
    public void createNetworkModification(UUID studyUuid, UUID nodeUuid, String modificationAttributes, String userId) {
        handleCreateNetworkModification(studyUuid, nodeUuid, modificationAttributes, userId);
    }

    @Transactional
    public void updateNetworkModification(UUID studyUuid, String updateModificationAttributes, UUID nodeUuid, UUID modificationUuid, String userId) {
        handleUpdateNetworkModification(studyUuid, updateModificationAttributes, nodeUuid, modificationUuid, userId);
    }

    private void handleUpdateNetworkModification(UUID studyUuid, String updateModificationAttributes, UUID nodeUuid, UUID modificationUuid, String userId) {
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(nodeUuid);
        try {
            networkModificationRestService.updateModification(updateModificationAttributes, modificationUuid, userId);
            networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid);
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, nodeUuid, childrenUuids);
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    private void handleCreateNetworkModification(UUID studyUuid, UUID nodeUuid, String createModificationAttributes, String userId) {
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(nodeUuid);
        try {
            UUID groupUuid = networkModificationTreeService.getModificationGroupUuid(nodeUuid);
            List<RootNetworkEntity> studyRootNetworkEntities = rootNetworkService.getStudyRootNetworks(studyUuid);

            List<ModificationApplicationContext> modificationApplicationContexts = studyRootNetworkEntities.stream()
                .map(rootNetworkEntity -> rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rootNetworkEntity.getId(), nodeUuid, rootNetworkEntity.getNetworkUuid()))
                .toList();

            NetworkModificationsResult networkModificationResults =
                networkModificationRestService.createModification(groupUuid, Pair.of(createModificationAttributes, modificationApplicationContexts));

            if (networkModificationResults != null && networkModificationResults.modificationResults() != null) {
                int index = 0;
                // for each NetworkModificationResult, send an impact notification - studyRootNetworkEntities are ordered in the same way as networkModificationResults
                for (Optional<NetworkModificationResult> modificationResultOpt : networkModificationResults.modificationResults()) {
                    if (modificationResultOpt.isPresent() && studyRootNetworkEntities.get(index) != null) {
                        networkModificationTreeService.handleNetworkModificationApplyResult(studyUuid, nodeUuid, studyRootNetworkEntities.get(index).getId(), modificationResultOpt.get());
                    }
                    index++;
                }
            }
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, nodeUuid, childrenUuids);
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    @Transactional
    public void stashNetworkModifications(UUID studyUuid, UUID nodeUuid, List<UUID> modificationsUuids, String userId) {
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(nodeUuid);
        try {
            if (!networkModificationTreeService.getStudyUuidForNodeId(nodeUuid).equals(studyUuid)) {
                throw new StudyException(NOT_ALLOWED);
            }
            UUID groupId = networkModificationTreeService.getModificationGroupUuid(nodeUuid);
            networkModificationRestService.stashModifications(groupId, modificationsUuids, userId);
            networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid);
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, nodeUuid, childrenUuids);
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    @Transactional
    public void restoreNetworkModifications(UUID studyUuid, UUID nodeUuid, List<UUID> modificationsUuids, String userId) {
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(nodeUuid);
        try {
            if (!networkModificationTreeService.getStudyUuidForNodeId(nodeUuid).equals(studyUuid)) {
                throw new StudyException(NOT_ALLOWED);
            }
            UUID groupId = networkModificationTreeService.getModificationGroupUuid(nodeUuid);
            networkModificationRestService.restoreModifications(groupId, modificationsUuids, userId);
            networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid);
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, nodeUuid, childrenUuids);
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    @Transactional
    public void updateNetworkModificationsActivation(UUID studyUuid, UUID nodeUuid, List<UUID> modificationsUuids, String userId, boolean active) {
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(nodeUuid);
        try {
            if (!networkModificationTreeService.getStudyUuidForNodeId(nodeUuid).equals(studyUuid)) {
                throw new StudyException(NOT_ALLOWED);
            }
            networkModificationRestService.updateModificationsActivation(modificationsUuids, active, userId);
            networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid);
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, nodeUuid, childrenUuids);
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    @Transactional
    public void updateNetworkModificationsApplicabilityInRootNetwork(UUID studyUuid, UUID nodeUuid, UUID rootNetworkUuid, Set<UUID> modificationsUuids, String userId, boolean applicable) {
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(nodeUuid);
        networkModificationRestService.verifyModifications(networkModificationTreeService.getModificationGroupUuid(nodeUuid), modificationsUuids);
        try {
            if (!networkModificationTreeService.getStudyUuidForNodeId(nodeUuid).equals(studyUuid)) {
                throw new StudyException(NOT_ALLOWED);
            }
            // the applicability of a reference modification is held by its parent (the shared modification itself),
            // so changing it requires the right to write on it
            assertCanUpdateSharedModifications(new ArrayList<>(modificationsUuids), userId);
            networkModificationRestService.updateRootNetworkApplicability(new ArrayList<>(modificationsUuids),
                rootNetworkService.getRootNetworkTag(rootNetworkUuid), applicable, userId);
            networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid, rootNetworkUuid);
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, nodeUuid, Optional.of(rootNetworkUuid), childrenUuids);
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    /**
     * A shared modification holds the applicabilities used by every study referencing it: only a user allowed to write
     * on the shared element may change them.
     */
    private void assertCanUpdateSharedModifications(List<UUID> modificationsUuids, String userId) {
        List<UUID> sharedModificationsUuids = networkModificationRestService.getModificationReferences(modificationsUuids).stream()
            .map(ModificationReference::referencedId)
            .distinct()
            .toList();
        if (!sharedModificationsUuids.isEmpty()) {
            directoryService.checkPermission(sharedModificationsUuids, null, userId, PermissionType.WRITE, false);
        }
    }

    @Transactional
    public void moveNetworkModifications(
        @NonNull UUID studyUuid,
        @NonNull UUID originNodeUuid,
        @NonNull UUID targetNodeUuid,
        @NonNull List<ModificationMoveInfos> modificationInfos,
        boolean isTargetInDifferentNodeTree,
        String userId) {
        boolean isSameNode = originNodeUuid.equals(targetNodeUuid);
        List<UUID> targetChildrenUuids = networkModificationTreeService.getChildrenUuids(targetNodeUuid);
        List<UUID> originChildrenUuids = isSameNode ? List.of() : networkModificationTreeService.getChildrenUuids(originNodeUuid);

        try {
            List<RootNetworkEntity> rootNetworkEntities = rootNetworkService.getStudyRootNetworks(studyUuid);
            networkModificationTreeService.assertStudyContainsNode(studyUuid, targetNodeUuid);
            List<ModificationApplicationContext> applicationContexts = rootNetworkEntities.stream()
                .map(rn -> rootNetworkNodeInfoService.getNetworkModificationApplicationContext(rn.getId(), targetNodeUuid, rn.getNetworkUuid()))
                .toList();

            // Send all modifications operations in bulk
            NetworkModificationsResult result = networkModificationRestService.moveModifications(
                networkModificationTreeService.getModificationGroupUuid(originNodeUuid),
                networkModificationTreeService.getModificationGroupUuid(targetNodeUuid),
                modificationInfos, applicationContexts, isTargetInDifferentNodeTree, userId);
            if (result != null && isTargetInDifferentNodeTree) {
                handleNetworkModificationApplyResult(studyUuid, result.modificationResults(), rootNetworkEntities, targetNodeUuid);
            }

            // Update ModificationReference data
            // TODO this logic ought to be moved in network modification server
            List<UUID> allModificationUuids = modificationInfos.stream().map(ModificationMoveInfos::modificationUuid).toList();
            List<ModificationReference> allReferencesToMove = networkModificationRestService.getModificationReferences(allModificationUuids);
            Map<UUID, List<ModificationReference>> referencesByModification = allReferencesToMove.stream()
                .collect(Collectors.groupingBy(ModificationReference::modificationUuid));
            for (ModificationMoveInfos move : modificationInfos) {
                moveElementReferences(move.sourceCompositeUuid(), move.targetCompositeUuid(),
                    referencesByModification.getOrDefault(move.modificationUuid(), List.of()),
                    userId, studyUuid, targetNodeUuid, isSameNode);
            }
        } finally {
            notificationService.emitModificationsUpdated(studyUuid, targetNodeUuid, targetChildrenUuids);
            if (!isSameNode) {
                notificationService.emitModificationsUpdated(studyUuid, originNodeUuid, originChildrenUuids);
            }
        }
        notificationService.emitElementUpdated(studyUuid, userId);
    }

    /**
     * Repoints (never duplicates) node-references to shared composites when a move changes the modification's container:
     * - landing in a composite: the reference now targets that composite
     * - landing in a node's group: the reference now targets that node
     * Nothing to do when the modification stays in the same container (reorder).
     */
    private void moveElementReferences(UUID sourceCompositeUuid, UUID targetCompositeUuid,
                                       List<ModificationReference> modificationReferences,
                                       String userId, UUID studyUuid,
                                       UUID targetNodeUuid, boolean isSameNode) {
        if (modificationReferences.isEmpty() || isSameNode && Objects.equals(sourceCompositeUuid, targetCompositeUuid)) {
            return;
        }

        if (targetCompositeUuid != null) {
            updateElementsSharingLinks(modificationReferences, targetNodeUuid, targetCompositeUuid, ReferenceAttributes.ReferenceType.STUDY_NODE_NETWORK_MODIFICATION, userId);
        } else {
            updateElementsSharingLinks(modificationReferences, studyUuid, targetNodeUuid, ReferenceAttributes.ReferenceType.STUDY_NODE, userId);
        }
    }

    private void updateElementsSharingLinks(List<ModificationReference> modificationReferences, UUID rootContainerId, UUID containerId,
                                           ReferenceAttributes.ReferenceType targetReferenceType, String userId) {
        Map<UUID, List<ReferenceAttributes>> referencesAttributesByReferencedId = new LinkedHashMap<>();
        for (ModificationReference ref : modificationReferences) {
            referencesAttributesByReferencedId.computeIfAbsent(ref.referencedId(), k -> new ArrayList<>())
                .add(ReferenceAttributes.createReferenceAttributes(ref.modificationUuid(), rootContainerId, containerId, targetReferenceType));
        }
        directoryService.updateSharingLinks(referencesAttributesByReferencedId, userId);
    }

    private void handleNetworkModificationApplyResult(UUID studyUuid, List<Optional<NetworkModificationResult>> modificationResults, List<RootNetworkEntity> rootNetworkEntities, UUID impactedNode) {
        int index = 0;

        // for each NetworkModificationResult, send an impact notification - studyRootNetworkEntities are ordered in the same way as networkModificationResults
        for (Optional<NetworkModificationResult> modificationResultOpt : modificationResults) {
            if (modificationResultOpt.isPresent() && rootNetworkEntities.get(index) != null) {
                networkModificationTreeService.handleNetworkModificationApplyResult(studyUuid, impactedNode, rootNetworkEntities.get(index).getId(), modificationResultOpt.get());
            }
            index++;
        }
    }

    @Transactional
    public UUID assembleModificationsIntoComposite(
        UUID targetStudyUuid,
        UUID targetNodeUuid,
        List<UUID> modificationsUuids,
        String userId) {
        UUID newCompositeUuid;
        List<UUID> childrenUuids = networkModificationTreeService.getChildrenUuids(targetNodeUuid);
        try {
            networkModificationTreeService.assertStudyContainsNode(targetStudyUuid, targetNodeUuid);
            newCompositeUuid = networkModificationRestService.assembleModificationsIntoComposite(modificationsUuids, userId);
        } finally {
            notificationService.emitModificationsUpdated(targetStudyUuid, targetNodeUuid, childrenUuids);
        }
        notificationService.emitElementUpdated(targetStudyUuid, userId);
        return newCompositeUuid;
    }

    @Transactional
    public boolean invalidateNodeTreeWhenMoveModifications(UUID studyUuid, UUID targetNodeUuid, UUID originNodeUuid) {
        boolean isTargetInDifferentNodeTree = !targetNodeUuid.equals(originNodeUuid)
            && !networkModificationTreeService.isAChild(originNodeUuid, targetNodeUuid);

        networkModificationTreeService.invalidateNodeTree(studyUuid, originNodeUuid, InvalidateNodeTreeParameters.ALL);

        if (isTargetInDifferentNodeTree) {
            networkModificationTreeService.invalidateNodeTreeWithLF(studyUuid, targetNodeUuid, InvalidateNodeTreeParameters.ComputationsInvalidationMode.ALL);
        }

        return isTargetInDifferentNodeTree;
    }

    @Transactional
    public void invalidateNodeTreeWhenMoveModification(UUID studyUuid, UUID nodeUuid) {
        networkModificationTreeService.invalidateNodeTree(studyUuid, nodeUuid, InvalidateNodeTreeParameters.ALL);
    }

    @Transactional
    public void buildNode(@NonNull UUID studyUuid, @NonNull UUID nodeUuid, @NonNull UUID rootNetworkUuid, @NonNull String userId) {
        networkModificationTreeService.buildNode(studyUuid, nodeUuid, rootNetworkUuid, userId, null);
    }

    @Transactional
    public void buildNodes(@NonNull UUID studyUuid, @NonNull List<UUID> nodeUuids, @NonNull UUID rootNetworkUuid, @NonNull String userId) {
        nodeUuids.forEach(nodeUuid -> networkModificationTreeService.buildNode(studyUuid, nodeUuid, rootNetworkUuid, userId, null));
    }

    @Transactional(readOnly = true)
    public boolean isNodeBuilt(@NonNull UUID nodeUuid, @NonNull UUID rootNetworkUuid) {
        return networkModificationTreeService.getNodeBuildStatus(nodeUuid, rootNetworkUuid).isBuilt();
    }

    @Transactional(readOnly = true)
    public NodeBuildStatus getNodeBuildStatus(UUID nodeUuid, UUID rootNetworkUuid) {
        return networkModificationTreeService.getNodeBuildStatus(nodeUuid, rootNetworkUuid);
    }

    public void unshareAllReferencesInStudy(@NonNull final UUID studyUuid, @NonNull final String userId) {
        Map<UUID, List<UUID>> referencesAffectedByNode = networkModificationTreeService.getAllNotStashedNetworkModificationNodes(studyUuid)
            .stream()
            .map(NodeEntity::getIdNode)
            .collect(Collectors.toMap(nodeUuid -> nodeUuid, this::getAllModificationReferences));
        runUnshareModificationReferences(studyUuid, referencesAffectedByNode, userId);
    }

    public void unshareAllReferencesInNode(@NonNull final UUID studyUuid, @NonNull final UUID nodeUuid, @NonNull final String userId) {
        runUnshareModificationReferences(studyUuid, Map.of(nodeUuid, getAllModificationReferences(nodeUuid)), userId);
    }

    private List<UUID> getAllModificationReferences(UUID nodeUuid) {
        UUID groupUuid = networkModificationTreeService.getModificationGroupUuid(nodeUuid);
        return networkModificationRestService.getModificationReferences(groupUuid).stream()
            .map(ModificationReference::modificationUuid).toList();
    }

    private void runUnshareModificationReferences(UUID studyUuid, Map<UUID, List<UUID>> referencesByNode, String userId) {
        Map<UUID, List<UUID>> referencesAffectedByNode = referencesByNode.entrySet()
            .stream()
            .filter(entry -> !entry.getValue().isEmpty())
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        if (referencesAffectedByNode.isEmpty()) {
            return;
        }

        nodeActivityRunnerService.runWith(UNSHARE_MODIFICATIONS, studyUuid, new ArrayList<>(referencesAffectedByNode.keySet()),
            () -> unshareModificationReferences(studyUuid, referencesAffectedByNode, userId));
    }

    public void unshareModificationReferences(@NonNull UUID studyUuid, Map<UUID, List<UUID>> referencesAffectedByNode, String userId) {
        // a single remote call for all the references, then every affected node is notified
        List<UUID> allModificationReferenceUuids = referencesAffectedByNode.values().stream().flatMap(List::stream).toList();
        networkModificationRestService.unshareModificationReferences(allModificationReferenceUuids, userId);
        referencesAffectedByNode.forEach((nodeUuid, modificationReferenceUuids) ->
                notificationService.emitModificationsUpdated(studyUuid, nodeUuid, modificationReferenceUuids));
    }

    @Transactional(readOnly = true)
    public Map<UUID, Set<UUID>> getSecurityNodesToRebuild(UUID studyUuid, UUID node1Uuid, UUID node2Uuid) {
        // if node 1 and 2 are in the same "subtree", rebuild only the highest one - otherwise, rebuild both
        List<UUID> nodesToReBuild = networkModificationTreeService.getHighestNodeUuids(node1Uuid, node2Uuid)
            .stream()
            .filter(Predicate.not(networkModificationTreeService::isRootOrConstructionNode)).toList();

        return nodesToReBuild.stream().collect(Collectors.toMap(
            nodeUuid -> nodeUuid,
            nodeUuid -> getRootNetworkWhereNodeIsBuilt(studyUuid, nodeUuid)
        ));
    }

    private Set<UUID> getRootNetworkWhereNodeIsBuilt(UUID studyUuid, UUID nodeUuid) {
        return getNodeBuildStatusByRootNetwork(studyUuid, nodeUuid).entrySet().stream()
            .filter(entry -> entry.getValue().isBuilt())
            .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    private Map<UUID, NodeBuildStatus> getNodeBuildStatusByRootNetwork(UUID studyUuid, UUID nodeUuid) {
        return rootNetworkService.getStudyRootNetworks(studyUuid).stream().collect(Collectors.toMap(
            RootNetworkEntity::getId,
            rn -> rootNetworkNodeInfoService.getRootNetworkNodeInfo(nodeUuid, rn.getId()).map(rni -> rni.getNodeBuildStatus().toDto()).orElseThrow(() -> new StudyException(NOT_FOUND,
                "Root network not found"))
        ));
    }
}
