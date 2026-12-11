import { get, writable } from 'svelte/store';
import { authUser } from './auth.js';
import { registerCommands, unregisterCommands } from './commands.js';
import { pickInitial } from './initialSelection.js';
import { PARAM, readParam, writeParams } from './urlState.js';

const CLUSTERS_ENDPOINT = '/api/registry/clusters';
const UNAUTHORIZED_STATUSES = [401, 403];
const NOT_FOUND_STATUS = 404;

const queryString = (params) =>
  Object.entries(params)
    .map(([name, value]) => `${name}=${encodeURIComponent(value)}`)
    .join('&');

const capitalize = (word) => word[0].toUpperCase() + word.slice(1);

function endsSession(response) {
  if (!UNAUTHORIZED_STATUSES.includes(response.status)) return false;
  authUser.set(false);
  return true;
}

async function readJson(response) {
  if (!response.ok) throw new Error(`HTTP ${response.status}`);
  return response.json();
}

/**
 * State and actions shared by the pages that browse one kind of item per Kafka cluster
 * (ACL principals, topics): cluster list, item list with sync status, selected item detail,
 * active tab, URL deep links and command-palette entries.
 *
 * It is a Svelte store (`$browser` gives the state); call `loadClusters()` once on mount and
 * `destroy()` on teardown.
 *
 * config: {
 *   commandSource, itemNoun,           // palette source id and singular noun ('topic')
 *   selectionParam,                    // URL param holding the selected item (PARAM.TOPIC)
 *   endpoints: { list, status, detail, detailParam },
 *   nameOf(item) -> string,
 *   tabIds: string[]
 * }
 */
export function createClusterBrowser(config) {
  const { commandSource, itemNoun, selectionParam, endpoints, nameOf, tabIds } = config;

  let requestedCluster = readParam(PARAM.CLUSTER);
  let requestedSelection = readParam(selectionParam);

  const state = writable({
    clusters: [],
    selectedClusterName: null,
    loadingClusters: true,
    clustersError: null,
    items: [],
    itemNames: [],
    loadingItems: false,
    itemsError: null,
    status: null,
    selectedName: null,
    detail: null,
    loadingDetail: false,
    detailError: null,
    activeTab: pickInitial(tabIds, readParam(PARAM.TAB))
  });

  const patch = (changes) => state.update((current) => ({ ...current, ...changes }));

  async function loadClusters() {
    patch({ loadingClusters: true, clustersError: null });
    try {
      const response = await fetch(CLUSTERS_ENDPOINT);
      if (endsSession(response)) return;
      const clusters = await readJson(response);
      patch({ clusters });
      if (clusters.length > 0) {
        await selectCluster(pickInitial(clusters, requestedCluster));
      }
    } catch (error) {
      patch({ clustersError: error.message });
    } finally {
      requestedCluster = null;
      patch({ loadingClusters: false });
    }
  }

  async function selectCluster(clusterName) {
    patch({ selectedClusterName: clusterName });
    writeParams({ [PARAM.CLUSTER]: clusterName, [selectionParam]: null });
    await loadItems();
  }

  async function loadItems() {
    const { selectedClusterName } = get(state);
    if (!selectedClusterName) return;
    patch({
      loadingItems: true,
      itemsError: null,
      items: [],
      itemNames: [],
      status: null,
      selectedName: null,
      detail: null
    });
    const clusterQuery = queryString({ clusterName: selectedClusterName });
    try {
      const [itemsResponse, statusResponse] = await Promise.all([
        fetch(`${endpoints.list}?${clusterQuery}`),
        fetch(`${endpoints.status}?${clusterQuery}`)
      ]);
      if (endsSession(itemsResponse)) return;
      // Not built yet for this cluster (the refresh job hasn't run): an empty list, not an error.
      if (itemsResponse.status === NOT_FOUND_STATUS) return;
      const items = await readJson(itemsResponse);
      const itemNames = items.map(nameOf);
      patch({ items, itemNames, status: statusResponse.ok ? await statusResponse.json() : null });
      if (itemNames.length > 0) {
        await selectItem(pickInitial(itemNames, requestedSelection));
      }
    } catch (error) {
      patch({ itemsError: error.message });
    } finally {
      requestedSelection = null;
      patch({ loadingItems: false });
    }
  }

  async function selectItem(name) {
    const { selectedClusterName } = get(state);
    patch({ selectedName: name, detail: null, detailError: null, loadingDetail: true });
    writeParams({ [selectionParam]: name });
    const query = queryString({ clusterName: selectedClusterName, [endpoints.detailParam]: name });
    try {
      patch({ detail: await readJson(await fetch(`${endpoints.detail}?${query}`)) });
    } catch (error) {
      patch({ detailError: error.message });
    } finally {
      patch({ loadingDetail: false });
    }
  }

  function selectTab(tabId) {
    patch({ activeTab: tabId });
    writeParams({ [PARAM.TAB]: tabId });
  }

  function buildCommands({ itemNames, clusters, selectedClusterName }) {
    return [
      ...itemNames.map((name) => ({
        id: `${itemNoun}:${name}`,
        label: `Open ${itemNoun} ${name}`,
        group: capitalize(itemNoun),
        run: () => selectItem(name)
      })),
      ...clusters
        .filter((name) => name !== selectedClusterName)
        .map((name) => ({
          id: `cluster:${name}`,
          label: `Switch to cluster ${name}`,
          group: 'Cluster',
          run: () => selectCluster(name)
        }))
    ];
  }

  let publishedFor = {};
  const stopPublishing = state.subscribe((current) => {
    const { itemNames, clusters, selectedClusterName } = current;
    const unchanged =
      publishedFor.itemNames === itemNames &&
      publishedFor.clusters === clusters &&
      publishedFor.selectedClusterName === selectedClusterName;
    if (unchanged) return;
    publishedFor = { itemNames, clusters, selectedClusterName };
    registerCommands(commandSource, buildCommands(current));
  });

  function destroy() {
    stopPublishing();
    unregisterCommands(commandSource);
  }

  return { subscribe: state.subscribe, loadClusters, selectCluster, loadItems, selectItem, selectTab, destroy };
}
