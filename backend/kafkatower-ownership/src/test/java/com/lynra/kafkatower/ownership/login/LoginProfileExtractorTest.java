package com.lynra.kafkatower.ownership.login;

import com.lynra.kafkatower.security.SecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.ldap.userdetails.LdapUserDetails;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoginProfileExtractorTest {

    private final SecurityProperties security = new SecurityProperties();
    private final LoginProfileExtractor extractor = new LoginProfileExtractor(security);

    private OAuth2AuthenticationToken oidcLogin(Map<String, Object> claims) {
        OidcIdToken token = new OidcIdToken("t", Instant.now(), Instant.now().plusSeconds(60), claims);
        DefaultOidcUser user = new DefaultOidcUser(AuthorityUtils.createAuthorityList("ROLE_USER"), token);
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "oidc");
    }

    private LdapUserDetails ldapUser(String dn, String... authorities) {
        LdapUserDetails user = mock(LdapUserDetails.class);
        when(user.getDn()).thenReturn(dn);
        when(user.getUsername()).thenReturn("alice");
        when(user.getAuthorities()).thenAnswer(call -> List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
        return user;
    }

    @Test
    void jaasUsesTheUsernameAndHasNoGroups() {
        var auth = new UsernamePasswordAuthenticationToken(
                User.withUsername("alice").password("x").roles("ADMIN").build(), "x", AuthorityUtils.createAuthorityList("ROLE_ADMIN"));

        LoginProfile profile = extractor.extract(auth).orElseThrow();

        assertThat(profile.id()).isEqualTo("alice");
        assertThat(profile.displayName()).isEqualTo("alice");
        assertThat(profile.groups()).isEmpty();
    }

    @Test
    void oidcUsesTheSubAsIdTheNameClaimAsDisplayNameAndTheGroupClaimAsGroups() {
        security.getOidc().setAdminClaim("groups");

        LoginProfile profile = extractor.extract(oidcLogin(Map.of("sub", "sub-1", "name", "Alice A",
                "preferred_username", "alice", "groups", List.of("pay-devs", "ops")))).orElseThrow();

        assertThat(profile.id()).isEqualTo("sub-1");
        assertThat(profile.displayName()).isEqualTo("Alice A");
        assertThat(profile.groups()).containsExactlyInAnyOrder("pay-devs", "ops");
        assertThat(profile.caseInsensitive()).isFalse();
    }

    @Test
    void oidcFallsBackToThePreferredUsernameThenToTheId() {
        security.getOidc().setAdminClaim("groups");

        assertThat(extractor.extract(oidcLogin(Map.of("sub", "s1", "preferred_username", "alice"))).orElseThrow().displayName())
                .isEqualTo("alice");
        assertThat(extractor.extract(oidcLogin(Map.of("sub", "s2"))).orElseThrow().displayName()).isEqualTo("s2");
    }

    @Test
    void oidcAcceptsASingleStringGroupAndMissingGroupClaims() {
        security.getOidc().setAdminClaim("groups");

        assertThat(extractor.extract(oidcLogin(Map.of("sub", "s1", "groups", "pay-devs"))).orElseThrow().groups())
                .containsExactly("pay-devs");
        assertThat(extractor.extract(oidcLogin(Map.of("sub", "s2"))).orElseThrow().groups()).isEmpty();
    }

    @Test
    void ldapTakesTheCommonNameFromTheDnAndTheGroupsFromTheRawAuthorities() {
        var principal = ldapUser("cn=Alice Example,ou=people,dc=corp", "ROLE_PAY-DEVS", "ROLE_OPS");
        var auth = new UsernamePasswordAuthenticationToken(principal, "x", AuthorityUtils.createAuthorityList("ROLE_ADMIN"));

        LoginProfile profile = extractor.extract(auth).orElseThrow();

        assertThat(profile.displayName()).isEqualTo("Alice Example");
        assertThat(profile.groups()).containsExactlyInAnyOrder("PAY-DEVS", "OPS");
        assertThat(profile.caseInsensitive()).isTrue();
    }

    @Test
    void ldapFallsBackToTheIdWithoutACommonNameOrDn() {
        var withoutCn = new UsernamePasswordAuthenticationToken(ldapUser("uid=alice,dc=corp"), "x", AuthorityUtils.NO_AUTHORITIES);
        var withoutDn = new UsernamePasswordAuthenticationToken(ldapUser(null), "x", AuthorityUtils.NO_AUTHORITIES);
        var badDn = new UsernamePasswordAuthenticationToken(ldapUser("not a dn"), "x", AuthorityUtils.NO_AUTHORITIES);

        for (var auth : List.of(withoutCn, withoutDn, badDn)) {
            assertThat(extractor.extract(auth).orElseThrow().displayName()).isEqualTo(auth.getName());
        }
    }

    @Test
    void anonymousUnauthenticatedAndOtherPrincipalsYieldNoProfile() {
        var anonymous = new AnonymousAuthenticationToken("k", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        var unauthenticated = new UsernamePasswordAuthenticationToken("alice", "x");
        var plainString = new UsernamePasswordAuthenticationToken("alice", "x", AuthorityUtils.NO_AUTHORITIES);

        assertThat(extractor.extract(anonymous)).isEqualTo(Optional.empty());
        assertThat(extractor.extract(unauthenticated)).isEmpty();
        assertThat(extractor.extract(plainString)).isEmpty();
        assertThat(extractor.extract(null)).isEmpty();
    }
}
