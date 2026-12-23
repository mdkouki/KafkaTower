package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.service.ArchiveFilter;
import com.lynra.kafkatower.ownership.service.ArchiveService;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import com.lynra.kafkatower.ownership.view.ArchivePage;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** The archive of treated requests, searchable and exportable; scoped to the viewer's teams unless they are an admin. */
@RestController
@ConditionalOnTopicOwnershipEnabled
@RequestMapping("/api/ownership/archive")
public class ArchiveController {

    private static final int DEFAULT_PAGE_SIZE = 50;

    private final ViewerResolver viewerResolver;
    private final ArchiveService archiveService;

    public ArchiveController(ViewerResolver viewerResolver, ArchiveService archiveService) {
        this.viewerResolver = viewerResolver;
        this.archiveService = archiveService;
    }

    @GetMapping
    public ArchivePage search(Authentication authentication, @ModelAttribute ArchiveQueryParameters queryParameters,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        return archiveService.search(viewerResolver.resolve(authentication), queryParameters.toFilter(), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(Authentication authentication, @ModelAttribute ArchiveQueryParameters queryParameters) {
        String csv = archiveService.exportCsv(viewerResolver.resolve(authentication), queryParameters.toFilter());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ownership-archive.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    /** The archive filter as query parameters; the dates are inclusive days in UTC. */
    public static class ArchiveQueryParameters {
        private String topic;
        private String cluster;
        private String requester;
        private Long requestingTeamId;
        private Long owningTeamId;
        private boolean noOwningTeam;
        private RequestState outcome;
        private RequestType type;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate from;
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        private LocalDate to;
        private boolean byRequestDate;

        public void setTopic(String topic) {
            this.topic = topic;
        }

        public void setCluster(String cluster) {
            this.cluster = cluster;
        }

        public void setRequester(String requester) {
            this.requester = requester;
        }

        public void setRequestingTeamId(Long requestingTeamId) {
            this.requestingTeamId = requestingTeamId;
        }

        public void setOwningTeamId(Long owningTeamId) {
            this.owningTeamId = owningTeamId;
        }

        public void setNoOwningTeam(boolean noOwningTeam) {
            this.noOwningTeam = noOwningTeam;
        }

        public void setOutcome(RequestState outcome) {
            this.outcome = outcome;
        }

        public void setType(RequestType type) {
            this.type = type;
        }

        public void setFrom(LocalDate from) {
            this.from = from;
        }

        public void setTo(LocalDate to) {
            this.to = to;
        }

        public void setByRequestDate(boolean byRequestDate) {
            this.byRequestDate = byRequestDate;
        }

        ArchiveFilter toFilter() {
            return new ArchiveFilter(topic, cluster, requester, requestingTeamId, owningTeamId, noOwningTeam, outcome,
                    type, from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant(),
                    to == null ? null : to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant(), byRequestDate);
        }
    }
}
