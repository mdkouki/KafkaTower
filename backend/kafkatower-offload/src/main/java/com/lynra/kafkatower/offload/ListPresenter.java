package com.lynra.kafkatower.offload;

import java.util.List;

/**
 * How a tool shows a list to the LLM. A tool hands over the whole list and the presenter decides
 * what part of it reaches the LLM context; the tool knows nothing about where the rest goes.
 */
public interface ListPresenter {

    /** One bullet per item under a "title (N):" line. */
    String block(String title, List<String> items);

    /** All items on one "label (N): a, b, c" line. */
    String inline(String label, List<String> items);
}
