package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.kafka.GroupInfo;
import com.lynra.kafkatower.kafka.GroupLookupException;
import com.lynra.kafkatower.kafka.GroupService;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    private final TopicAccess topicAccess;

    public GroupController(GroupService groupService, TopicAccess topicAccess) {
        this.groupService = groupService;
        this.topicAccess = topicAccess;
    }

    @GetMapping("/{group}")
    public ResponseEntity<GroupInfo> getGroupState(
            @PathVariable("group") String group,
            @RequestParam("clusterName") String clusterName,
            Authentication user) {
        try {
            GroupInfo info = groupService.getGroupState(group, clusterName);
            if (info == null) return ResponseEntity.notFound().build();
            if (topicAccess.isUnrestricted(user)) return ResponseEntity.ok(info);
            Set<String> accessible = Set.copyOf(topicAccess.filter(user, clusterName, info.topicNames()));
            return ResponseEntity.ok(info.restrictedTo(accessible::contains));
        } catch (GroupLookupException e) {
            return ResponseEntity.status(503).build();
        }
    }
}