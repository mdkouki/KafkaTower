package com.lynra.kafkatower.offload.bulk;

import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import com.lynra.kafkatower.offload.ToolTruncationAdvice;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class BulkOperationTruncationAdvice implements ToolTruncationAdvice {

    private static final String ADVICE = "Read fewer items per call: use slice with a smaller number of items, "
            + "or chunk, filter or group_by first.";

    @Override
    public Set<String> toolNames() {
        return Set.of(OffloadingListPresenter.BULK_TOOL_NAME);
    }

    @Override
    public String advice() {
        return ADVICE;
    }
}
