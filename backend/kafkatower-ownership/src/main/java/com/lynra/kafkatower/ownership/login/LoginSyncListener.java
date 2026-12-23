package com.lynra.kafkatower.ownership.login;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.service.KnownUserService;
import com.lynra.kafkatower.ownership.service.TeamMembershipSync;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

/**
 * On every successful login: remembers the user and brings their group-based team memberships up to
 * date. A failure here never fails the login.
 */
@Component
@ConditionalOnTopicOwnershipEnabled
public class LoginSyncListener {

    private static final Logger log = LoggerFactory.getLogger(LoginSyncListener.class);

    private final LoginProfileExtractor extractor;
    private final KnownUserService knownUsers;
    private final TeamMembershipSync membershipSync;

    public LoginSyncListener(LoginProfileExtractor extractor, KnownUserService knownUsers,
                             TeamMembershipSync membershipSync) {
        this.extractor = extractor;
        this.knownUsers = knownUsers;
        this.membershipSync = membershipSync;
    }

    @EventListener
    void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
        sync(event.getAuthentication());
    }

    @EventListener
    void onInteractiveLogin(InteractiveAuthenticationSuccessEvent event) {
        sync(event.getAuthentication());
    }

    void sync(Authentication authentication) {
        try {
            extractor.extract(authentication).ifPresent(profile -> {
                knownUsers.signedIn(profile.id(), profile.displayName());
                membershipSync.sync(profile.id(), profile.groups(), profile.caseInsensitive());
            });
        } catch (RuntimeException failure) {
            log.warn("Could not record the login for topic ownership: {}", failure.toString());
        }
    }
}
