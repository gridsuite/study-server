/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.dependencies;

import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;

public class ServiceDependenciesTest {
    private static final Set<Class> MAIN_SERVICES = Set.of(StudyService.class);

    @Test
    void testForbiddenDependencies() {
        for (Class<?> mainService : MAIN_SERVICES) {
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
}
