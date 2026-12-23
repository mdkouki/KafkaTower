package com.lynra.kafkatower.ownership.login;

import com.lynra.kafkatower.ownership.service.KnownUserService;
import com.lynra.kafkatower.ownership.service.TeamMembershipSync;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;

import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginSyncListenerTest {

    private final LoginProfileExtractor extractor = mock(LoginProfileExtractor.class);
    private final KnownUserService knownUsers = mock(KnownUserService.class);
    private final TeamMembershipSync membershipSync = mock(TeamMembershipSync.class);
    private final LoginSyncListener listener = new LoginSyncListener(extractor, knownUsers, membershipSync);
    private final Authentication authentication = new UsernamePasswordAuthenticationToken("alice", "x");

    @Test
    void aSuccessfulLoginRemembersTheUserAndSyncsTheirGroupMemberships() {
        when(extractor.extract(authentication)).thenReturn(Optional.of(new LoginProfile("alice", "Alice", Set.of("g"), true)));

        listener.onAuthenticationSuccess(new AuthenticationSuccessEvent(authentication));

        verify(knownUsers).signedIn("alice", "Alice");
        verify(membershipSync).sync("alice", Set.of("g"), true);
    }

    @Test
    void anInteractiveLoginIsHandledTheSameWay() {
        when(extractor.extract(authentication)).thenReturn(Optional.of(new LoginProfile("alice", "Alice", Set.of(), false)));

        listener.onInteractiveLogin(new InteractiveAuthenticationSuccessEvent(authentication, getClass()));

        verify(knownUsers).signedIn("alice", "Alice");
        verify(membershipSync).sync("alice", Set.of(), false);
    }

    @Test
    void anAuthenticationWithoutProfileIsIgnored() {
        when(extractor.extract(authentication)).thenReturn(Optional.empty());

        listener.onAuthenticationSuccess(new AuthenticationSuccessEvent(authentication));

        verify(knownUsers, never()).signedIn(anyString(), anyString());
        verify(membershipSync, never()).sync(anyString(), anyCollection(), anyBoolean());
    }

    @Test
    void aFailureWhileRecordingNeverFailsTheLogin() {
        when(extractor.extract(any())).thenReturn(Optional.of(new LoginProfile("alice", "Alice", Set.of(), false)));
        doThrow(new IllegalStateException("db down")).when(knownUsers).signedIn("alice", "Alice");

        listener.onAuthenticationSuccess(new AuthenticationSuccessEvent(authentication));

        verify(membershipSync, never()).sync(anyString(), anyCollection(), anyBoolean());
    }
}
