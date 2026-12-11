package com.lynra.kafkatower.offload.collections;

import com.lynra.kafkatower.offload.CollectionReferenceExpander;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.stream.Collectors;

/** Replaces every {@link CollectionReference} in a finished answer with the stored list it points to. */
@Component
public class StoredCollectionExpander implements CollectionReferenceExpander {

    static final String EXPIRED_LIST = "(this list is no longer available, ask again to regenerate it)";

    private final CollectionStore store;

    public StoredCollectionExpander(CollectionStore store) {
        this.store = store;
    }

    @Override
    public String expand(String answer) {
        if (answer == null) {
            return null;
        }
        return CollectionReference.PATTERN.matcher(answer)
                .replaceAll(match -> Matcher.quoteReplacement(listFor(match.group(1))));
    }

    private String listFor(String key) {
        return CollectionKey.parse(key).flatMap(store::find).map(StoredCollectionExpander::bulletList).orElse(EXPIRED_LIST);
    }

    private static String bulletList(List<String> items) {
        return items.stream().map(item -> "- " + item).collect(Collectors.joining("\n"));
    }
}
