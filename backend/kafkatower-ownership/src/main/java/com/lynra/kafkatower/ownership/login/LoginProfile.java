package com.lynra.kafkatower.ownership.login;

import java.util.Set;

/**
 * What a successful login tells about the user.
 *
 * @param groups          LDAP group names or OIDC group values; empty in jaas mode
 * @param caseInsensitive whether groups match team links ignoring case (LDAP) or exactly (OIDC)
 */
public record LoginProfile(String id, String displayName, Set<String> groups, boolean caseInsensitive) {
}
