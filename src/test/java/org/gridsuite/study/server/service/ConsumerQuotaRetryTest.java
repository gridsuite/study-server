/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gridsuite.study.server.dto.ComputationType;
import org.gridsuite.study.server.dto.NodeReceiver;
import org.gridsuite.study.server.dto.QuotaType;
import org.gridsuite.study.server.nodeactivity.NodeActivityRunnerService;
import org.gridsuite.study.server.notification.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.messaging.Message;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.gridsuite.study.server.StudyConstants.HEADER_RECEIVER;
import static org.gridsuite.study.server.StudyConstants.HEADER_USER_ID;
import static org.mockito.Mockito.*;

/**
 * @author Abdelsalem Hedhili <abdelsalem.hedhili at rte-france.com>
 */
//Todo delete this tests when we don't need to retry consumer quota release
class ConsumerQuotaRetryTest {
    private static final String USER_ID = "userId";
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final UserAdminService userAdminService = mock(UserAdminService.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final NetworkModificationTreeService treeService = mock(NetworkModificationTreeService.class);
    private final RootNetworkNodeInfoService nodeInfoService = mock(RootNetworkNodeInfoService.class);
    private final NodeActivityRunnerService activityService = mock(NodeActivityRunnerService.class);
    private final ConsumerService consumerService = new ConsumerService(objectMapper, notificationService, null, null, null,
            treeService, null, nodeInfoService, null, null, null, userAdminService, null, activityService, null, null, null);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(consumerService, "shouldCheckOperationQuotas", true);
    }

    private Message<String> stoppedMessage(UUID resultUuid) throws Exception {
        String receiver = objectMapper.writeValueAsString(new NodeReceiver(UUID.randomUUID(), UUID.randomUUID()));
        return MessageBuilder.withPayload("")
                .setHeader(HEADER_RECEIVER, receiver)
                .setHeader(HEADER_USER_ID, USER_ID)
                .setHeader("resultUuid", resultUuid.toString())
                .build();
    }

    @Test
    void testReleaseQuotaImmediately() throws Exception {
        UUID resultUuid = UUID.randomUUID();
        when(userAdminService.releaseQuota(USER_ID, resultUuid)).thenReturn(true);

        consumerService.consumeCalculationStopped(stoppedMessage(resultUuid), ComputationType.LOAD_FLOW);

        verify(notificationService).emitQuotaChange(USER_ID, QuotaType.LOAD_FLOW);
        verify(userAdminService, after(2300).times(1)).releaseQuota(USER_ID, resultUuid);
        verify(notificationService, times(1)).emitQuotaChange(USER_ID, QuotaType.LOAD_FLOW);
    }

    @Test
    void testReleaseQuotaAfterRetry() throws Exception {
        UUID resultUuid = UUID.randomUUID();
        when(userAdminService.releaseQuota(USER_ID, resultUuid)).thenReturn(false, true);

        consumerService.consumeCalculationStopped(stoppedMessage(resultUuid), ComputationType.LOAD_FLOW);

        verify(userAdminService, after(1500).times(1)).releaseQuota(USER_ID, resultUuid);
        verify(notificationService, never()).emitQuotaChange(USER_ID, QuotaType.LOAD_FLOW);
        verify(notificationService, timeout(4000)).emitQuotaChange(USER_ID, QuotaType.LOAD_FLOW);
        verify(userAdminService, after(2300).times(2)).releaseQuota(USER_ID, resultUuid);
        verify(notificationService, times(1)).emitQuotaChange(USER_ID, QuotaType.LOAD_FLOW);
    }

    @Test
    void testReleaseQuotaRetryFails() throws Exception {
        UUID resultUuid = UUID.randomUUID();
        when(userAdminService.releaseQuota(USER_ID, resultUuid)).thenReturn(false);

        consumerService.consumeCalculationStopped(stoppedMessage(resultUuid), ComputationType.LOAD_FLOW);

        verify(userAdminService, timeout(4000).times(2)).releaseQuota(USER_ID, resultUuid);
        verify(userAdminService, after(2300).times(2)).releaseQuota(USER_ID, resultUuid);
        verify(notificationService, never()).emitQuotaChange(USER_ID, QuotaType.LOAD_FLOW);
    }
}
