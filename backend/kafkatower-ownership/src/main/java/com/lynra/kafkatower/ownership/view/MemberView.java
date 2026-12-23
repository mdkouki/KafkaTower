package com.lynra.kafkatower.ownership.view;

import com.lynra.kafkatower.ownership.domain.MemberSource;

public record MemberView(String userId, String displayName, MemberSource source) {
}
