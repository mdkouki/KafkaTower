package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.service.KnownUserService;
import com.lynra.kafkatower.ownership.service.TeamService;
import com.lynra.kafkatower.ownership.view.TeamView;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Admin-only team management; the role is enforced by the {@code /api/admin/**} rule. */
@RestController
@ConditionalOnTopicOwnershipEnabled
@RequestMapping("/api/admin/ownership")
public class TeamAdminController {

    private final TeamService teams;
    private final KnownUserService knownUsers;

    public TeamAdminController(TeamService teams, KnownUserService knownUsers) {
        this.teams = teams;
        this.knownUsers = knownUsers;
    }

    @GetMapping("/teams")
    public List<TeamView> teams() {
        return teams.all();
    }

    @PostMapping("/teams")
    @ResponseStatus(HttpStatus.CREATED)
    public TeamView create(@RequestBody RequestBodies.TeamName body) {
        return teams.create(body.name());
    }

    @PutMapping("/teams/{id}")
    public TeamView rename(@PathVariable long id, @RequestBody RequestBodies.TeamName body) {
        return teams.rename(id, body.name());
    }

    @DeleteMapping("/teams/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        teams.delete(id);
    }

    @PutMapping("/teams/{id}/groups")
    public TeamView linkGroups(@PathVariable long id, @RequestBody RequestBodies.Groups body) {
        return teams.linkGroups(id, body.groups() == null ? List.of() : body.groups());
    }

    @PostMapping("/teams/{id}/members")
    public TeamView addMember(@PathVariable long id, @RequestBody RequestBodies.Member body) {
        return teams.addMember(id, body.userId());
    }

    @DeleteMapping("/teams/{id}/members/{userId}")
    public TeamView removeMember(@PathVariable long id, @PathVariable String userId) {
        return teams.removeMember(id, userId);
    }

    @GetMapping("/users")
    public List<UserHit> users(@RequestParam(defaultValue = "") String query) {
        return knownUsers.search(query).stream().map(UserHit::of).toList();
    }

    public record UserHit(String id, String displayName) {
        static UserHit of(KnownUser user) {
            return new UserHit(user.getId(), user.getDisplayName());
        }
    }
}
