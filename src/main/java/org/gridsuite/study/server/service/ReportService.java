/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.study.server.service;

import com.powsybl.commons.report.ReportNode;
import lombok.NonNull;
import org.gridsuite.study.server.dto.Report;
import org.gridsuite.study.server.dto.ReportPage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @author Slimane amar <slimane.amar at rte-france.com>
 */
@Service
public class ReportService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReportService.class);

    private final ReportRestService reportRestService;

    @Autowired
    public ReportService(ReportRestService reportRestService) {
        this.reportRestService = reportRestService;
    }

    public Report getReport(@NonNull UUID id, @NonNull String defaultName, Set<String> severityLevels) {
        return reportRestService.getReport(id, defaultName, severityLevels);
    }

    public void deleteReports(@NonNull List<UUID> reportsUuids) {
        if (reportsUuids.isEmpty()) {
            return;
        }
        try {
            reportRestService.deleteReports(reportsUuids);
        } catch (Exception e) {
            LOGGER.error("Error while deleting reports : {}", e.getMessage());
        }
    }

    public ReportPage getPagedReportLogs(@NonNull UUID id, String messageFilter, Set<String> severityLevels, boolean paged, Pageable pageable) {
        return reportRestService.getPagedReportLogs(List.of(id), messageFilter, severityLevels, paged, pageable);
    }

    public ReportPage getPagedMultipleReportLogs(@NonNull List<UUID> reportIds, String messageFilter, Set<String> severityLevels, boolean paged, Pageable pageable) {
        return reportRestService.getPagedReportLogs(reportIds, messageFilter, severityLevels, paged, pageable);
    }

    public UUID duplicateReport(@NonNull UUID id) {
        try {
            return reportRestService.duplicateReport(id);
        } catch (Exception e) {
            LOGGER.error("Error while duplicating report : {}", e.getMessage());
            return UUID.randomUUID();
        }
    }

    public Set<String> getReportAggregatedSeverities(@NonNull UUID id) {
        return reportRestService.getReportAggregatedSeverities(id);
    }

    public String getSearchTermMatchesInFilteredLogs(
        @NonNull UUID reportId,
        Set<String> severityLevels,
        String messageFilter,
        @NonNull String searchTerm,
        int pageSize
    ) {
        return getSearchTermMatchesInMultipleFilteredLogs(List.of(reportId), severityLevels, messageFilter, searchTerm, pageSize);
    }

    public String getSearchTermMatchesInMultipleFilteredLogs(
        @NonNull List<UUID> reportIds,
        Set<String> severityLevels,
        String messageFilter,
        @NonNull String searchTerm,
        int pageSize
    ) {
        return reportRestService.getSearchTermMatches(reportIds, severityLevels, messageFilter, searchTerm, pageSize);
    }

    public void sendReport(UUID reportUuid, ReportNode reportNode) {
        reportRestService.sendReport(reportUuid, reportNode);
    }
}
