package com.lynra.kafkatower.offload.bulk;

import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import com.lynra.kafkatower.offload.ToolResultLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * How much of a stored list one {@code bulkOperation} call may print in full: bounded by item count
 * and by what {@link ToolResultLimiter} lets through, so a full read never arrives cut off.
 */
@Component
public class ReadBudget {

    private static final int TITLE_MARGIN_CHARS = 300;
    private static final int MAX_CHARS = ToolResultLimiter.MAX_CHARS - TITLE_MARGIN_CHARS;

    private final int maxItems;

    public ReadBudget(@Value("${agent.collections.max-full-items:500}") int maxItems) {
        this.maxItems = maxItems;
    }

    BulkResult.Everything everything(List<String> items) {
        if (items.size() > maxItems) {
            throw new BulkOperationException("The collection has " + items.size() + " items, more than the "
                    + maxItems + " that can be read at once. Narrow it with filter, group_by or chunk first.");
        }
        int chars = OffloadingListPresenter.renderedLength(items);
        if (chars > MAX_CHARS) {
            throw new BulkOperationException("Printing these " + items.size() + " items takes " + chars
                    + " characters, more than the " + MAX_CHARS + " one result can carry. Use slice with a smaller "
                    + "number of items, or narrow it with filter, group_by or chunk first.");
        }
        return new BulkResult.Everything(items);
    }
}
