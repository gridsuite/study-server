/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
@Service
public class NetworkMapNodeResolver {
    private final NetworkModificationTreeService networkModificationTreeService;

    public NetworkMapNodeResolver(NetworkModificationTreeService networkModificationTreeService) {
        this.networkModificationTreeService = networkModificationTreeService;
    }

    public UUID getNodeUuidToSearchIn(UUID nodeUuid, UUID rootNetworkUuid, boolean inUpstreamBuiltParentNode) {
        if (inUpstreamBuiltParentNode) {
            return networkModificationTreeService.doGetLastParentNodeBuiltUuid(nodeUuid, rootNetworkUuid);
        }
        return nodeUuid;
    }
}
