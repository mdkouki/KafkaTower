package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLimits;
import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.domain.KnownUserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/** The users who have signed in, which the admin picks team members from. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class KnownUserService {

    private final KnownUserRepository users;
    private final Clock clock;

    public KnownUserService(KnownUserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Transactional
    public void signedIn(String id, String displayName) {
        users.findById(id).ifPresentOrElse(
                user -> user.signedIn(displayName, clock.instant()),
                () -> users.save(new KnownUser(id, displayName, clock.instant())));
    }

    @Transactional(readOnly = true)
    public List<KnownUser> search(String text) {
        return users.search(text == null ? "" : text.trim(), PageRequest.of(0, OwnershipLimits.MAX_PICKER_RESULTS));
    }
}
