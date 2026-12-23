package com.lynra.kafkatower.ownership.view;

import java.util.List;

/** A request with everything recorded about it, for the archive's detail view. */
public record RequestDetail(RequestView request, List<PositionView> counterpartyDecisions,
                            List<SiblingView> batchSiblings, List<SiblingView> supersededRequests) {

    public record SiblingView(long id, String topic, String state) {
    }
}
