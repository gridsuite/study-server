/**
 * Copyright (c) 2024, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */

package org.gridsuite.study.server.service;

import org.gridsuite.study.server.dto.QuotaState;
import org.gridsuite.study.server.dto.QuotaType;
import org.gridsuite.study.server.dto.UserProfileInfos;
import org.gridsuite.study.server.error.StudyException;
import org.gridsuite.study.server.repository.QuotaConsumptionEntity;
import org.gridsuite.study.server.repository.QuotaConsumptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

import java.util.Map;
import java.util.UUID;

import static org.gridsuite.study.server.error.StudyBusinessErrorCode.MAX_OPERATION_TYPE_EXCEEDED;

/**
 * @author David Braquart <david.braquart at rte-france.com>
 */
@Service
public class UserAdminService {
    private static final Logger LOGGER = LoggerFactory.getLogger(UserAdminService.class);

    private final UserAdminRestService userAdminRestService;
    private final QuotaConsumptionRepository quotaConsumptionRepository;

    public UserAdminService(UserAdminRestService userAdminRestService,
                            QuotaConsumptionRepository quotaConsumptionRepository) {
        this.userAdminRestService = userAdminRestService;
        this.quotaConsumptionRepository = quotaConsumptionRepository;
    }

    public UserProfileInfos getUserProfile(String sub) {
        return userAdminRestService.getUserProfile(sub);
    }

    public Map<QuotaType, QuotaState> getUserQuotaState(String sub) {
        return userAdminRestService.getUserQuotaState(sub);
    }

    public Integer getCasesAlertThreshold() {
        return userAdminRestService.getCasesAlertThreshold();
    }

    public UUID consumeQuota(String sub, QuotaType quotaType) {
        try {
            return userAdminRestService.consumeQuota(sub, quotaType);
        } catch (HttpClientErrorException.TooManyRequests _) {
            throw new StudyException(MAX_OPERATION_TYPE_EXCEEDED, "Max number of " + quotaType.name() + " already reached");
        }
    }

    public void releaseQuotaId(String sub, UUID quotaId) {
        if (quotaId == null) {
            return;
        }
        try {
            userAdminRestService.releaseQuotaId(sub, quotaId);
        } catch (Exception e) {
            LOGGER.error("Could not release quota '{}' for user '{}'", quotaId, sub, e);
        }
    }

    @Transactional
    public void registerQuotaConsumption(UUID resultUuid, UUID quotaId) {
        if (quotaId == null) {
            return;
        }
        quotaConsumptionRepository.save(new QuotaConsumptionEntity(resultUuid, quotaId));
    }

    @Transactional
    public boolean releaseQuota(String sub, UUID resultUuid) {
        if (resultUuid == null) {
            return true;
        }
        return quotaConsumptionRepository.findById(resultUuid).map(mapping -> {
            releaseQuotaId(sub, mapping.getQuotaId());
            quotaConsumptionRepository.delete(mapping);
            return true;
        }).orElse(false);
    }

    @Transactional
    public void releaseFailedQuotaId(String sub, UUID quotaId) {
        quotaConsumptionRepository.findByQuotaId(quotaId).ifPresent(quotaConsumptionRepository::delete);
        releaseQuotaId(sub, quotaId);
    }
}
