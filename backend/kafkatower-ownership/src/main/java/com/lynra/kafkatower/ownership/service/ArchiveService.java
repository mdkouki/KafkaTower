package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLimits;
import com.lynra.kafkatower.ownership.OwnershipSettings;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.view.ArchivePage;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

/** Searches and exports the treated requests; users only see those their teams take part in. */
@Service
@ConditionalOnTopicOwnershipEnabled
@Transactional(readOnly = true)
public class ArchiveService {

    private static final List<String> CSV_HEADER = List.of("id", "batchId", "type", "outcome", "cluster", "topic",
            "requestingTeam", "counterpartyTeam", "owningTeamAtRequest", "requester", "reason", "requestedAt",
            "decidedBy", "decidedAt", "decisionComment", "supersededBy");

    private final ArchiveQueries archiveQueries;
    private final RequestViewAssembler requestViewAssembler;
    private final OwnershipSettings ownershipSettings;

    public ArchiveService(ArchiveQueries archiveQueries, RequestViewAssembler requestViewAssembler, OwnershipSettings ownershipSettings) {
        this.archiveQueries = archiveQueries;
        this.requestViewAssembler = requestViewAssembler;
        this.ownershipSettings = ownershipSettings;
    }

    public ArchivePage search(Viewer viewer, ArchiveFilter filter, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, OwnershipLimits.MAX_PAGE_SIZE));
        int pageIndex = Math.max(0, page);
        Collection<Long> visibleTeamIds = visibleTeamIdsOf(viewer);
        List<RequestOutcome> matchingOutcomes = archiveQueries.search(filter, visibleTeamIds, pageIndex * pageSize, pageSize);
        return new ArchivePage(viewsOf(viewer, matchingOutcomes), pageIndex, pageSize, archiveQueries.count(filter, visibleTeamIds));
    }

    /** The filtered archive as CSV, cut at the configured maximum number of rows. */
    public String exportCsv(Viewer viewer, ArchiveFilter filter) {
        List<RequestOutcome> matchingOutcomes = archiveQueries.search(filter, visibleTeamIdsOf(viewer), 0, ownershipSettings.csvMaxRows());
        CsvWriter csvWriter = new CsvWriter();
        csvWriter.row(CSV_HEADER);
        matchingOutcomes.forEach(outcome -> csvWriter.row(csvRow(outcome)));
        return csvWriter.text();
    }

    private static Collection<Long> visibleTeamIdsOf(Viewer viewer) {
        return viewer.admin() ? null : viewer.teamIds();
    }

    private List<RequestView> viewsOf(Viewer viewer, List<RequestOutcome> outcomes) {
        return requestViewAssembler.views(viewer, outcomes.stream().map(RequestOutcome::getRequest).toList());
    }

    private static List<Object> csvRow(RequestOutcome outcome) {
        OwnershipRequest request = outcome.getRequest();
        return List.of(request.getId(), nullToEmpty(request.getBatchId()), request.getType(), outcome.getState(), request.getCluster(), request.getTopic(),
                request.getInitiatorTeamName(), nullToEmpty(request.getCounterpartyTeamName()), nullToEmpty(request.getOwnerTeamName()),
                request.getRequesterName(), request.getReason(), request.getCreatedAt(), outcome.getActorName(), outcome.getDecidedAt(),
                nullToEmpty(outcome.getComment()), outcome.getSupersededByRequestId() == null ? "" : outcome.getSupersededByRequestId());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
