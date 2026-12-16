/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.dependencies;

import org.gridsuite.study.server.utils.annotations.MainService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.lang.reflect.Constructor;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * @author Slimane amar <slimane.amar at rte-france.com>
 */
public class ServiceDependenciesTest {
    private static final ClassPathScanningCandidateComponentProvider SERVICES_SCANNER =
            new ClassPathScanningCandidateComponentProvider(false);

    @Test
    void testForbiddenDependencies() {
        for (Class<?> mainService : getMainServices()) {
            for (Constructor<?> constructor : mainService.getDeclaredConstructors()) {
                for (Class<?> type : constructor.getParameterTypes()) {
                    assertFalse(
                            type != mainService && type.getAnnotationsByType(MainService.class).length > 0,
                            () -> mainService.getName() + ": injection forbidden : " + type.getName()
                    );
                }
            }
        }
    }

    private Set<Class<?>> getMainServices() {
        SERVICES_SCANNER.addIncludeFilter(new AnnotationTypeFilter(MainService.class));
        return SERVICES_SCANNER
                .findCandidateComponents("org.gridsuite.study.server")
                .stream()
                .map(beanDefinition -> {
                    try {
                        return Class.forName(beanDefinition.getBeanClassName());
                    } catch (ClassNotFoundException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .collect(Collectors.toSet());
    }
}
