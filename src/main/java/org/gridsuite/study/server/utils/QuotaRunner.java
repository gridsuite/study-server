/*
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.utils;

import org.gridsuite.study.server.dto.ComputationType;
import org.gridsuite.study.server.dto.QuotaType;
import org.gridsuite.study.server.service.StudyService;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * @author Ghiles Abdellah {@literal <ghiles.abdellah at rte-france.com>}
 */
public final class QuotaRunner {

    private QuotaRunner() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    public static void runComputationWithQuota(
            StudyService studyService,
            ComputationType computationType,
            String userId,
            Consumer<UUID> computation) {
        UUID quotaId = studyService.consumeQuota(computationType, userId);
        boolean succeeded = false;
        try {
            computation.accept(quotaId);
            succeeded = true;
        } finally {
            if (!succeeded) {
                studyService.releaseQuotaOnFailure(userId, quotaId);
            }
        }
    }

    public static UUID runWithQuota(
            StudyService studyService,
            QuotaType quotaType,
            String userId,
            UnaryOperator<UUID> computation) {
        return runWithQuota(studyService, quotaType, userId, (quotaId, acceptedResult) -> computation.apply(quotaId));
    }

    /**
     * The computation receives a callback to call as soon as the remote side has accepted the work and returned
     * its UUID. From that point the work cannot be cancelled, so the quota stays bound to that UUID
     * (it is released later when the work finishes on failure) instead of being released here.
     */
    @SuppressWarnings("checkstyle:IllegalCatch") // must also intercept Error to keep quota bound to accepted work, then rethrow
    public static UUID runWithQuota(
            StudyService studyService,
            QuotaType quotaType,
            String userId,
            BiFunction<UUID, Consumer<UUID>, UUID> computation) {
        UUID quotaId = studyService.consumeQuota(quotaType, userId);
        boolean succeeded = false;
        AtomicReference<UUID> acceptedResultUuid = new AtomicReference<>();
        AtomicBoolean quotaConsumptionRegistered = new AtomicBoolean();
        Consumer<UUID> onResultAccepted = resultUuid -> {
            // Set before registering so a failing registration is still known to be post-acceptance
            acceptedResultUuid.set(resultUuid);
            studyService.registerQuotaConsumption(resultUuid, quotaId);
            quotaConsumptionRegistered.set(true);
        };
        try {
            UUID result = computation.apply(quotaId, onResultAccepted);
            if (!quotaConsumptionRegistered.get()) {
                studyService.registerQuotaConsumption(result, quotaId);
            }
            succeeded = true;
            return result;
        } catch (RuntimeException | Error exception) {
            // Work was accepted but a later step failed: make sure the quota is bound to the running work
            UUID acceptedResult = acceptedResultUuid.get();
            if (acceptedResult != null && !quotaConsumptionRegistered.get()) {
                try {
                    studyService.registerQuotaConsumption(acceptedResult, quotaId);
                } catch (RuntimeException | Error registrationException) {
                    if (registrationException != exception) {
                        exception.addSuppressed(registrationException);
                    }
                }
            }
            throw exception;
        } finally {
            // Release only if the work was never accepted; otherwise the running work still owns the quota
            if (!succeeded && acceptedResultUuid.get() == null) {
                studyService.releaseQuotaOnFailure(userId, quotaId);
            }
        }
    }
}
