package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.view.RequestCounters;

/** How a viewer is told that requests wait for them; the only implementation is in-app, a mail or webhook one could be added. */
public interface OwnershipNotifier {

    RequestCounters countersFor(Viewer viewer);
}
