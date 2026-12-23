package com.lynra.kafkatower.ownership.login;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.security.SecurityProperties;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.ldap.userdetails.LdapUserDetails;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Reads the user id, display name and groups out of an authentication, by sign-in mode:
 * OIDC from the token claims, LDAP from the group authorities and the DN, JAAS from the username.
 */
@Component
@ConditionalOnTopicOwnershipEnabled
public class LoginProfileExtractor {

    private static final String ROLE_PREFIX = "ROLE_";
    private static final String OIDC_NAME = "name";
    private static final String OIDC_PREFERRED_USERNAME = "preferred_username";
    private static final String LDAP_COMMON_NAME = "cn";

    private final SecurityProperties security;

    public LoginProfileExtractor(SecurityProperties security) {
        this.security = security;
    }

    public Optional<LoginProfile> extract(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || authentication instanceof AnonymousAuthenticationToken
                || !StringUtils.hasText(authentication.getName())) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        String id = authentication.getName();
        if (principal instanceof OAuth2User oauth) {
            return Optional.of(new LoginProfile(id, oidcDisplayName(oauth, id), oidcGroups(oauth), false));
        }
        if (principal instanceof LdapUserDetails ldap) {
            return Optional.of(new LoginProfile(id, ldapDisplayName(ldap, id), ldapGroups(ldap), true));
        }
        if (principal instanceof UserDetails) {
            return Optional.of(new LoginProfile(id, id, Set.of(), false));
        }
        return Optional.empty();
    }

    private static String oidcDisplayName(OAuth2User user, String fallback) {
        return firstText(fallback, user.<String>getAttribute(OIDC_NAME), user.<String>getAttribute(OIDC_PREFERRED_USERNAME));
    }

    private Set<String> oidcGroups(OAuth2User user) {
        String claim = security.getOidc().getAdminClaim();
        Object value = StringUtils.hasText(claim) ? user.getAttribute(claim) : null;
        if (value instanceof Collection<?> values) {
            return values.stream().map(String::valueOf).filter(StringUtils::hasText).collect(Collectors.toSet());
        }
        return value instanceof String single && StringUtils.hasText(single) ? Set.of(single) : Set.of();
    }

    private static Set<String> ldapGroups(LdapUserDetails user) {
        return user.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .map(authority -> authority.startsWith(ROLE_PREFIX) ? authority.substring(ROLE_PREFIX.length()) : authority)
                .collect(Collectors.toSet());
    }

    private static String ldapDisplayName(LdapUserDetails user, String fallback) {
        if (!StringUtils.hasText(user.getDn())) {
            return fallback;
        }
        try {
            return new LdapName(user.getDn()).getRdns().stream()
                    .filter(rdn -> LDAP_COMMON_NAME.equalsIgnoreCase(rdn.getType()))
                    .map(Rdn::getValue).map(String::valueOf).findFirst().filter(StringUtils::hasText).orElse(fallback);
        } catch (InvalidNameException invalidName) {
            return fallback;
        }
    }

    private static String firstText(String fallback, String... candidates) {
        for (String candidate : candidates) {
            if (StringUtils.hasText(candidate)) {
                return candidate;
            }
        }
        return fallback;
    }
}
