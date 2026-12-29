/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service.directory;

import lombok.NonNull;
import org.gridsuite.study.server.dto.ModificationReference;
import org.gridsuite.study.server.dto.ReferenceAttributes;
import org.gridsuite.study.server.dto.networkexport.PermissionType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * @author David Braquart <david.braquart at rte-france.com>
 */
@Service
public class DirectoryService {
    public static final String CASE = "CASE";
    public static final String MODIFICATION = "MODIFICATION";
    public static final String PARAM_IDS = DirectoryRestService.PARAM_IDS;
    public static final String PARAM_ACCESS_TYPE = DirectoryRestService.PARAM_ACCESS_TYPE;
    public static final String PARAM_TARGET_DIRECTORY_UUID = DirectoryRestService.PARAM_TARGET_DIRECTORY_UUID;
    public static final String PARAM_RECURSIVE_CHECK = DirectoryRestService.PARAM_RECURSIVE_CHECK;
    private final DirectoryRestService directoryRestService;

    @Autowired
    public DirectoryService(DirectoryRestService directoryRestService) {
        this.directoryRestService = directoryRestService;
    }

    public DirectoryService(String baseUri, org.springframework.web.client.RestClient restClient) {
        this(new DirectoryRestService(baseUri, restClient));
    }

    public void setDirectoryServerServerBaseUri(String baseUri) {
        directoryRestService.setDirectoryServerServerBaseUri(baseUri);
    }

    public Map<UUID, String> getElementNames(Set<UUID> elementUuids) {
        Objects.requireNonNull(elementUuids);
        if (elementUuids.isEmpty()) {
            return Map.of();
        }
        return directoryRestService.getElementNames(elementUuids);
    }

    public String getElements(List<UUID> elementUuids, List<String> elementTypes, boolean strictMode, String userId) {
        return directoryRestService.getElements(elementUuids, elementTypes, strictMode, userId);
    }

    public boolean elementExists(UUID directoryUuid, String elementName, String type) {
        return directoryRestService.elementExists(directoryUuid, elementName, type);
    }

    public void createSharingLinks(List<ModificationReference> references, UUID studyUuid, UUID nodeUuid, String userId) {
        createSharingLinks(references, studyUuid, nodeUuid, false, userId);
    }

    public void createSharingLinks(List<ModificationReference> references, UUID studyUuid, UUID nodeUuid, boolean recreate, String userId) {
        // one call per referenced shared element, carrying all its references
        for (Map.Entry<UUID, List<ReferenceAttributes>> entry : groupReferenceAttributesByReferencedId(references, studyUuid, nodeUuid).entrySet()) {
            createSharingLinks(entry.getKey(), entry.getValue(), recreate, userId);
        }
    }

    public void updateSharingLinks(List<ModificationReference> references, UUID studyUuid, UUID nodeUuid, String userId) {
        updateSharingLinks(groupReferenceAttributesByReferencedId(references, studyUuid, nodeUuid), userId);
    }

    public void updateSharingLinks(Map<UUID, List<ReferenceAttributes>> referencesAttributesByReferencedId, String userId) {
        for (Map.Entry<UUID, List<ReferenceAttributes>> entry : referencesAttributesByReferencedId.entrySet()) {
            updateSharingLinks(entry.getKey(), entry.getValue(), userId);
        }
    }

    public void removeSharingLinks(List<ModificationReference> references, String userId) {
        // one call per referenced shared element, carrying all its references
        Map<UUID, List<UUID>> referenceUuidsByReferencedId = new LinkedHashMap<>();
        for (ModificationReference ref : references) {
            referenceUuidsByReferencedId.computeIfAbsent(ref.referencedId(), k -> new ArrayList<>()).add(ref.modificationUuid());
        }
        for (Map.Entry<UUID, List<UUID>> entry : referenceUuidsByReferencedId.entrySet()) {
            removeSharingLinks(entry.getKey(), entry.getValue(), userId);
        }
    }

    private static Map<UUID, List<ReferenceAttributes>> groupReferenceAttributesByReferencedId(List<ModificationReference> references, UUID studyUuid, UUID nodeUuid) {
        Map<UUID, List<ReferenceAttributes>> referenceAttributesByReferencedId = new LinkedHashMap<>();
        for (ModificationReference ref : references) {
            referenceAttributesByReferencedId.computeIfAbsent(ref.referencedId(), k -> new ArrayList<>()).add(toReferenceAttributes(ref, studyUuid, nodeUuid));
        }
        return referenceAttributesByReferencedId;
    }

    /**
     * a modification-reference at the root of the node group is registered as used by the node of the study,
     * one nested in a composite as used by this composite of the node
     */
    private static ReferenceAttributes toReferenceAttributes(ModificationReference ref, UUID studyUuid, UUID nodeUuid) {
        boolean insideComposite = ref.containerId() != null;
        return ReferenceAttributes.createReferenceAttributes(
                ref.modificationUuid(),
                insideComposite ? nodeUuid : studyUuid,
                insideComposite ? ref.containerId() : nodeUuid,
                insideComposite ? ReferenceAttributes.ReferenceType.STUDY_NODE_NETWORK_MODIFICATION
                        : ReferenceAttributes.ReferenceType.STUDY_NODE);
    }

    public void createSharingLinks(@NonNull UUID elementUuid, @NonNull List<ReferenceAttributes> referencesAttributes, boolean recreate, String userId) {
        directoryRestService.createSharingLinks(elementUuid, referencesAttributes, recreate, userId);
    }

    /**
     * remove references from the shared modification in directory server in a single call
     * @param referenceUuids uuids of the 'Modification references' to remove
     * @param userId id of the user who caused the unreferencing
     * @param sharedElementUuid uuid of the referenced shared element in the directory-server
     */
    public void removeSharingLinks(UUID sharedElementUuid, List<UUID> referenceUuids, String userId) {
        directoryRestService.removeSharingLinks(sharedElementUuid, referenceUuids, userId);
    }

    public void createElement(UUID directoryUuid, String description, UUID elementUuid, String elementName, String type, String userId, boolean allowNewName) {
        directoryRestService.createElement(directoryUuid, description, elementUuid, elementName, type, userId, allowNewName);
    }

    public void checkPermission(List<UUID> elementUuids, UUID targetDirectoryUuid, String userId, PermissionType permissionType, boolean recursiveCheck) {
        directoryRestService.checkPermission(elementUuids, targetDirectoryUuid, userId, permissionType, recursiveCheck);
    }

    /**
     * update element sharing links in directory server in a single call, so they point to a new container after a move.
     * the rows to update are identified by {@code elementUuid} (the referenced shared element) and, for each entry,
     * the {@code referenceId} carried by its {@code ReferenceAttributes} (the modification-reference itself); each
     * {@code ReferenceAttributes} also carries the new location.
     * @param elementUuid uuid of the referenced shared element in the directory-server
     * @param referencesAttributes new attributes of the modification-references
     * @param userId id of the user who moves the references
     */
    public void updateSharingLinks(@NonNull UUID elementUuid, @NonNull List<ReferenceAttributes> referencesAttributes, String userId) {
        directoryRestService.updateSharingLinks(elementUuid, referencesAttributes, userId);
    }

    public int getUserCasesCount() {
        return directoryRestService.getUserCasesCount();
    }
}
