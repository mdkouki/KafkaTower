package com.lynra.kafkatower.offload.presentation;

import com.lynra.kafkatower.offload.ListPresenter;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Renders the list a tool found. A list within the inline limits (item count and total characters)
 * is shown in full; a larger one is parked in the {@link CollectionStore} and only its size, the
 * retrieval key and a snippet of shortened rows reach the LLM, which then uses the
 * {@value #BULK_TOOL_NAME} tool to filter, group or page through it. The key comes before the
 * snippet so that no cut-off of the tool result can remove it.
 */
@Component
public class OffloadingListPresenter implements ListPresenter {

    public static final String BULK_TOOL_NAME = "bulkOperation";
    static final int INLINE_MAX_CHARS = 2_000;
    static final int SNIPPET_ROW_MAX_CHARS = 200;
    private static final String ROW_INDENT = "  - ";
    private static final String EMPTY_LIST = "(none)";
    private static final String SHORTENED_ROW_MARK = "...";

    private final CollectionStore store;
    private final OffloadRecorder recorder;
    private final int inlineLimit;

    public OffloadingListPresenter(CollectionStore store, OffloadRecorder recorder,
                                   @Value("${agent.collections.inline-limit:5}") int inlineLimit) {
        this.store = store;
        this.recorder = recorder;
        this.inlineLimit = inlineLimit;
    }

    public int inlineLimit() {
        return inlineLimit;
    }

    /** Characters {@link #completeBlock} prints for these items, titles aside. */
    public static int renderedLength(List<String> items) {
        return items.stream().mapToInt(item -> ROW_INDENT.length() + item.length() + 1).sum();
    }

    @Override
    public String block(String title, List<String> items) {
        if (items.isEmpty()) {
            return title + " (0): " + EMPTY_LIST + "\n";
        }
        if (fitsInline(items)) {
            return completeBlock(title, items);
        }
        return snippetBlock(title, items, offload(title, items));
    }

    /**
     * Rows for a result that falls into groups, such as the output of {@code group_by} or {@code chunk}. A
     * group within the inline limits is listed in full, a larger one gets a key of its own. Those keys
     * address members of one stored collection, so the groups cost no storage of their own until the LLM
     * opens one, however many there are.
     */
    public String groups(String title, Map<String, List<String>> groups) {
        CollectionKey parent = CollectionKey.random();
        List<String> rows = new ArrayList<>();
        List<List<String>> members = new ArrayList<>();
        List<OffloadedCollection> memberCollections = new ArrayList<>();
        for (Map.Entry<String, List<String>> group : groups.entrySet()) {
            List<String> groupItems = group.getValue();
            members.add(groupItems);
            if (groupItems.isEmpty() || fitsInline(groupItems)) {
                rows.add(inlineRow(group.getKey(), groupItems));
                continue;
            }
            CollectionKey member = parent.child(members.size() - 1);
            memberCollections.add(new OffloadedCollection(member, group.getKey(), groupItems.size()));
            rows.add(offloadedInlineRow(group.getKey(), groupItems, member));
        }
        if (memberCollections.isEmpty()) {
            return block(title, rows);
        }
        store.putGrouped(parent, rows, members);
        if (fitsInline(rows)) {
            memberCollections.forEach(recorder::offloaded);
            return completeBlock(title, rows);
        }
        recorder.offloaded(new OffloadedCollection(parent, title, rows.size()));
        return snippetBlock(title, rows, parent);
    }

    private String snippetBlock(String title, List<String> items, CollectionKey key) {
        StringBuilder text = new StringBuilder(title).append(" (").append(items.size()).append("): Collection key: ")
                .append(key).append(" (").append(items.size()).append(" items stored). Use ")
                .append(BULK_TOOL_NAME).append(" with this key (operation all for every item, slice to page) ")
                .append("or to count, filter, group or sort it. Snippet:\n");
        items.stream().limit(inlineLimit).forEach(item -> text.append(ROW_INDENT).append(shortened(item)).append('\n'));
        if (items.size() > inlineLimit) {
            text.append("  ... ").append(items.size() - inlineLimit).append(" more not shown.\n");
        }
        return text.toString();
    }

    /** Every item, however many: for the explicit request to read a whole collection. */
    public String completeBlock(String title, List<String> items) {
        StringBuilder text = new StringBuilder(title).append(" (").append(items.size()).append("):");
        if (items.isEmpty()) {
            return text.append(' ').append(EMPTY_LIST).append('\n').toString();
        }
        text.append('\n');
        items.forEach(item -> text.append(ROW_INDENT).append(item).append('\n'));
        return text.toString();
    }

    @Override
    public String inline(String label, List<String> items) {
        if (items.isEmpty() || fitsInline(items)) {
            return inlineRow(label, items);
        }
        return offloadedInlineRow(label, items, offload(label, items));
    }

    private String inlineRow(String label, List<String> items) {
        if (items.isEmpty()) {
            return label + " (0): " + EMPTY_LIST;
        }
        return label + " (" + items.size() + "): " + String.join(", ", items);
    }

    private String offloadedInlineRow(String label, List<String> items, CollectionKey key) {
        String snippet = items.stream().limit(inlineLimit).map(OffloadingListPresenter::shortened)
                .collect(Collectors.joining(", "));
        String more = items.size() > inlineLimit ? ", ... +" + (items.size() - inlineLimit) + " more" : "";
        return label + " (" + items.size() + ") [collection key: " + key + ", use " + BULK_TOOL_NAME
                + " to access the content]: " + snippet + more;
    }

    private CollectionKey offload(String title, List<String> items) {
        CollectionKey key = store.put(items);
        recorder.offloaded(new OffloadedCollection(key, title, items.size()));
        return key;
    }

    private boolean fitsInline(List<String> items) {
        return items.size() <= inlineLimit && renderedLength(items) <= INLINE_MAX_CHARS;
    }

    private static String shortened(String row) {
        return row.length() <= SNIPPET_ROW_MAX_CHARS ? row : row.substring(0, SNIPPET_ROW_MAX_CHARS) + SHORTENED_ROW_MARK;
    }
}
