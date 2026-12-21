/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, you can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.controller;

import org.gridsuite.study.server.networkmodificationtree.dto.InsertMode;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.service.StudyService;
import org.gridsuite.study.server.service.StudyTreeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DuplicateTreeAuthorizationTest {
    private final UUID target = UUID.randomUUID();
    private final UUID source = UUID.randomUUID();
    private final UUID subtree = UUID.randomUUID();
    private final UUID reference = UUID.randomUUID();
    private AnnotationConfigApplicationContext context;
    private StudyTreeController controller;
    private StudyController studyController;
    private StudyTreeService studyTreeService;
    private StudyService studyService;
    private NodeActivityRunnerService nodeActivityRunnerService;
    private AuthorizationStub authorization;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext();
        context.getBeanFactory().registerSingleton("treeService", mock(StudyTreeService.class));
        context.getBeanFactory().registerSingleton("studyService", mock(StudyService.class));
        context.getBeanFactory().registerSingleton("nodeActivityRunnerService", mock(NodeActivityRunnerService.class));
        context.register(Config.class);
        context.refresh();
        controller = context.getBean(StudyTreeController.class);
        studyController = context.getBean(StudyController.class);
        studyTreeService = context.getBean(StudyTreeService.class);
        studyService = context.getBean(StudyService.class);
        nodeActivityRunnerService = context.getBean(NodeActivityRunnerService.class);
        doAnswer(invocation -> {
            invocation.getArgument(3, Runnable.class).run();
            return null;
        }).when(nodeActivityRunnerService).runWith(any(), any(), anyList(), any(Runnable.class));
        authorization = context.getBean(AuthorizationStub.class);
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated("user", "password", java.util.List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    void allowsCopyWhenTargetIsWritableAndSourceIsReadable() {
        authorization.writable = target;
        authorization.readable = source;
        assertEquals(200, controller.duplicateSubtree(target, source, subtree, reference).getStatusCode().value());
        verify(studyTreeService).duplicateStudySubtree(source, target, subtree, reference, "user");
    }

    @Test
    void deniesCopyWithoutTargetWriteAccess() {
        authorization.readable = source;
        assertThrows(AccessDeniedException.class, () -> controller.duplicateSubtree(target, source, subtree, reference));
        verifyNoInteractions(studyTreeService);
    }

    @Test
    void deniesCopyWithoutSourceReadAccess() {
        authorization.writable = target;
        assertThrows(AccessDeniedException.class, () -> controller.duplicateSubtree(target, source, subtree, reference));
        verifyNoInteractions(studyTreeService);
    }

    @Test
    void allowsCopyWithinSameStudy() {
        authorization.writable = target;
        authorization.readable = target;
        assertEquals(200, controller.duplicateSubtree(target, target, subtree, reference).getStatusCode().value());
        verify(studyTreeService).duplicateStudySubtree(target, target, subtree, reference, "user");
    }

    @Test
    void allowsNodeCopyWithoutSourceWhenTargetIsReadableAndWritable() {
        authorization.writable = target;
        authorization.readable = target;
        assertEquals(200, studyController.duplicateNode(target, null, subtree, reference, InsertMode.CHILD).getStatusCode().value());
        verify(studyService).duplicateStudyNode(target, target, subtree, reference, InsertMode.CHILD, "user");
    }

    @Test
    void deniesNodeCopyWithoutSourceWhenTargetIsNotReadable() {
        authorization.writable = target;
        assertThrows(AccessDeniedException.class, () -> studyController.duplicateNode(target, null, subtree, reference, InsertMode.CHILD));
        verifyNoInteractions(studyService, nodeActivityRunnerService);
    }

    @Test
    void allowsNodeCopyFromReadableSource() {
        authorization.writable = target;
        authorization.readable = source;
        assertEquals(200, studyController.duplicateNode(target, source, subtree, reference, InsertMode.CHILD).getStatusCode().value());
        verify(studyService).duplicateStudyNode(source, target, subtree, reference, InsertMode.CHILD, "user");
    }

    @Test
    void deniesNodeCopyFromUnreadableSource() {
        authorization.writable = target;
        authorization.readable = target;
        assertThrows(AccessDeniedException.class, () -> studyController.duplicateNode(target, source, subtree, reference, InsertMode.CHILD));
        verifyNoInteractions(studyService, nodeActivityRunnerService);
    }

    @Test
    void deniesNodeCopyWithoutTargetWriteAccess() {
        authorization.readable = target;
        assertThrows(AccessDeniedException.class, () -> studyController.duplicateNode(target, null, subtree, reference, InsertMode.CHILD));
        verifyNoInteractions(studyService, nodeActivityRunnerService);
    }

    public static class AuthorizationStub {
        UUID writable;
        UUID readable;

        public boolean canWrite(UUID studyUuid) {
            return studyUuid != null && studyUuid.equals(writable);
        }

        public boolean canRead(UUID studyUuid) {
            return studyUuid != null && studyUuid.equals(readable);
        }
    }

    @TestConfiguration
    @EnableMethodSecurity
    static class Config {
        @Bean
        AuthorizationStub authorizationService() {
            return new AuthorizationStub();
        }

        @Bean
        StudyTreeController treeController(StudyTreeService studyTreeService, NodeActivityRunnerService nodeActivityRunnerService) {
            return new StudyTreeController(null, nodeActivityRunnerService, null, null, studyTreeService);
        }

        @Bean
        StudyController studyController(StudyService studyService, NodeActivityRunnerService nodeActivityRunnerService) {
            return new StudyController(studyService, null, null, null, null, null, null, nodeActivityRunnerService, null, null, null, null, null);
        }
    }
}
