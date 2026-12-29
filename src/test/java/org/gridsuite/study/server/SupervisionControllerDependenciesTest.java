/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.gridsuite.study.server.controller.supervision.SupervisionComputationController;
import org.gridsuite.study.server.controller.supervision.SupervisionIndexationController;
import org.gridsuite.study.server.controller.supervision.SupervisionStudyController;
import org.gridsuite.study.server.service.RootNetworkIndexationService;
import org.gridsuite.study.server.service.loadflow.LoadFlowInvalidationService;
import org.gridsuite.study.server.service.supervision.SupervisionComputationService;
import org.gridsuite.study.server.service.supervision.SupervisionIndexationService;
import org.gridsuite.study.server.service.supervision.SupervisionStudyService;
import org.gridsuite.study.server.utils.annotations.MainService;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Hugo Marcellin <hugo.marcelin at rte-france.com>
 */
class SupervisionControllerDependenciesTest {
    private static final Map<Class<?>, Class<?>> CONTROLLER_SERVICES = Map.of(
        SupervisionStudyController.class, SupervisionStudyService.class,
        SupervisionComputationController.class, SupervisionComputationService.class,
        SupervisionIndexationController.class, SupervisionIndexationService.class);

    private static final Set<Class<?>> SERVICES_AND_SHARED_COMPONENTS = Set.of(
        SupervisionStudyService.class,
        SupervisionComputationService.class,
        SupervisionIndexationService.class,
        RootNetworkIndexationService.class,
        LoadFlowInvalidationService.class);

    @Test
    void eachNewControllerHasOnlyItsAssociatedMainServiceDependency() {
        CONTROLLER_SERVICES.forEach((controller, service) -> {
            Constructor<?>[] constructors = controller.getDeclaredConstructors();
            assertThat(constructors).hasSize(1);
            assertThat(constructors[0].getParameterTypes()).containsExactly(service);
            assertThat(service.isAnnotationPresent(MainService.class)).isTrue();
        });
    }

    @Test
    void movedEndpointsKeepAuthorizationAndOpenApiGrouping() {
        Map<Class<?>, Integer> routeCounts = Map.of(
            SupervisionStudyController.class, 6, SupervisionComputationController.class, 1, SupervisionIndexationController.class, 11);
        routeCounts.forEach((controller, count) -> {
            assertThat(controller.getAnnotation(Tag.class).name()).isEqualTo("Study server - Supervision");
            var endpoints = Arrays.stream(controller.getDeclaredMethods())
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)).toList();
            assertThat(endpoints).hasSize(count).allSatisfy(method ->
                assertThat(method.getAnnotation(PreAuthorize.class).value()).isEqualTo("true"));
        });
    }

    @Test
    void newMainServicesAndSharedComponentsDoNotDependOnAnotherMainService() {
        SERVICES_AND_SHARED_COMPONENTS.forEach(component -> {
            for (Constructor<?> constructor : component.getDeclaredConstructors()) {
                assertThat(constructor.getParameterTypes())
                    .as("constructor dependencies of %s", component.getSimpleName())
                    .noneMatch(dependency -> dependency.isAnnotationPresent(MainService.class));
            }
            for (Field field : component.getDeclaredFields()) {
                assertThat(field.getType().isAnnotationPresent(MainService.class))
                    .as("field dependency %s on %s", field.getName(), component.getSimpleName())
                    .isFalse();
            }
        });
    }
}
