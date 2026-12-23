package com.lynra.kafkatower.ownership.view;

import java.util.List;

public record ArchivePage(List<RequestView> items, int page, int size, long total) {
}
