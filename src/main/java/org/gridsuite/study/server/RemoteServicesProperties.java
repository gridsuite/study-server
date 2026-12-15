/**
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.gridsuite.study.server.service.FrontService;
import org.gridsuite.study.server.service.client.RemoteServiceName;
import org.hibernate.validator.constraints.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.*;

/**
 * @author David Braquart <david.braquart at rte-france.com>
 */
@Validated
@Component
@ConfigurationProperties(prefix = "gridsuite")
@AllArgsConstructor
@NoArgsConstructor
@Data
public class RemoteServicesProperties {
    @NotNull private Map<String, Service> services = new HashMap<>();
    @NotNull private EnumMap<FrontService, List<String>> remoteServiceViewFilter = new EnumMap<>(FrontService.class);
    @NotNull private List<String> remoteServiceViewDefault = new ArrayList<>(Arrays.stream(RemoteServiceName.values())
        .map(RemoteServiceName::serviceName)
        .toList());

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class Service {
        @URL private String baseUri;
        private boolean optional = false;
    }

    public String getServiceUri(String serviceName) {
        Service service = services.get(serviceName);
        if (service == null || service.getBaseUri() == null) {
            return "http://" + serviceName + "/";
        }
        return service.getBaseUri();
    }

    public EnumSet<RemoteServiceName> getServicesForView(@Nullable FrontService view) {
        List<String> serviceNames = view == null
                ? null
                : remoteServiceViewFilter.get(view);
        if (serviceNames == null) {
            serviceNames = remoteServiceViewDefault;
        }
        return serviceNames.stream()
                .map(RemoteServiceName::valueOfServiceName)
                .collect(() -> EnumSet.noneOf(RemoteServiceName.class), EnumSet::add, EnumSet::addAll);
    }
}
