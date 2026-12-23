package com.lynra.kafkatower.ownership.service;

import java.util.List;

/** An approved request and the competing requests that were closed because of it. */
public record ApprovalResult(long requestId, List<Long> supersededRequestIds) {
}
