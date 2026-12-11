import { get } from 'svelte/store';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { authUser } from './auth.js';
import { commands } from './commands.js';
import { createClusterBrowser } from './clusterBrowser.js';
import { PARAM, readParam } from './urlState.js';

const COMMAND_SOURCE = 'test-items';

const config = () => ({
  commandSource: COMMAND_SOURCE,
  itemNoun: 'topic',
  selectionParam: PARAM.TOPIC,
  endpoints: { list: '/items', status: '/items/status', detail: '/items/detail', detailParam: 'topic' },
  nameOf: (item) => item.name,
  tabIds: ['details', 'content']
});

const jsonResponse = (body, status = 200) => ({ ok: status >= 200 && status < 300, status, json: async () => body });

function stubBackend(routes) {
  const fetchMock = vi.fn(async (url) => {
    const path = url.split('?')[0];
    const route = routes[path];
    if (!route) throw new Error(`unexpected request ${url}`);
    return typeof route === 'function' ? route(url) : route;
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const healthyRoutes = (overrides = {}) => ({
  '/api/registry/clusters': jsonResponse(['prod', 'staging']),
  '/items': jsonResponse([{ name: 'orders' }, { name: 'payments' }]),
  '/items/status': jsonResponse({ builtAt: '2026-12-04T12:00:00Z' }),
  '/items/detail': (url) => jsonResponse({ name: new URL(url, 'http://x').searchParams.get('topic') }),
  ...overrides
});

let browser;

beforeEach(() => {
  window.history.replaceState(null, '', '/');
  authUser.set(null);
});

afterEach(() => {
  browser?.destroy();
  browser = null;
  vi.unstubAllGlobals();
});

describe('loading', () => {
  it('selects the first cluster and first item, and loads its detail', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.selectedClusterName).toBe('prod');
    expect(state.itemNames).toEqual(['orders', 'payments']);
    expect(state.selectedName).toBe('orders');
    expect(state.detail).toEqual({ name: 'orders' });
    expect(state.status).toEqual({ builtAt: '2026-12-04T12:00:00Z' });
    expect(state.loadingClusters).toBe(false);
    expect(state.loadingItems).toBe(false);
  });

  it('honours a cluster, selection and tab deep-linked in the URL', async () => {
    window.history.replaceState(null, '', '/?cluster=staging&topic=payments&tab=content');
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.selectedClusterName).toBe('staging');
    expect(state.selectedName).toBe('payments');
    expect(state.activeTab).toBe('content');
  });

  it('falls back to the first entries when the deep link points at something unknown', async () => {
    window.history.replaceState(null, '', '/?cluster=gone&topic=missing&tab=nope');
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.selectedClusterName).toBe('prod');
    expect(state.selectedName).toBe('orders');
    expect(state.activeTab).toBe('details');
  });

  it('uses the deep-linked selection only on the first load', async () => {
    window.history.replaceState(null, '', '/?topic=payments');
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();
    await browser.selectCluster('staging');

    expect(get(browser).selectedName).toBe('orders');
  });

  it('treats a 404 list as empty rather than an error', async () => {
    stubBackend(healthyRoutes({ '/items': jsonResponse({}, 404) }));
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.items).toEqual([]);
    expect(state.itemsError).toBeNull();
    expect(state.loadingItems).toBe(false);
  });

  it('reports a failed list load and stops loading', async () => {
    stubBackend(healthyRoutes({ '/items': jsonResponse({}, 500) }));
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.itemsError).toBe('HTTP 500');
    expect(state.loadingItems).toBe(false);
  });

  it('reports a failed cluster load', async () => {
    stubBackend(healthyRoutes({ '/api/registry/clusters': jsonResponse({}, 500) }));
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.clustersError).toBe('HTTP 500');
    expect(state.loadingClusters).toBe(false);
  });

  it('does nothing further when there are no clusters', async () => {
    const fetchMock = stubBackend(healthyRoutes({ '/api/registry/clusters': jsonResponse([]) }));
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    expect(get(browser).selectedClusterName).toBeNull();
    expect(fetchMock).toHaveBeenCalledOnce();
  });

  it('signs the user out when the session is rejected', async () => {
    stubBackend(healthyRoutes({ '/api/registry/clusters': jsonResponse({}, 401) }));
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    expect(get(authUser)).toBe(false);
    expect(get(browser).loadingClusters).toBe(false);
  });

  it('keeps the list loaded when only the detail fails', async () => {
    stubBackend(healthyRoutes({ '/items/detail': jsonResponse({}, 500) }));
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const state = get(browser);
    expect(state.itemNames).toEqual(['orders', 'payments']);
    expect(state.detailError).toBe('HTTP 500');
    expect(state.loadingDetail).toBe(false);
  });

  it('sends the cluster and the item name URL-encoded', async () => {
    const fetchMock = stubBackend(
      healthyRoutes({ '/items': jsonResponse([{ name: 'a b&c' }]), '/api/registry/clusters': jsonResponse(['eu west']) })
    );
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const urls = fetchMock.mock.calls.map(([url]) => url);
    expect(urls).toContain('/items?clusterName=eu%20west');
    expect(urls).toContain('/items/detail?clusterName=eu%20west&topic=a%20b%26c');
  });
});

describe('actions', () => {
  it('selecting an item loads its detail and updates the URL', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();
    await browser.selectItem('payments');

    expect(get(browser).detail).toEqual({ name: 'payments' });
    expect(readParam(PARAM.TOPIC)).toBe('payments');
  });

  it('switching cluster reloads the list and replaces the selection param', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();
    await browser.selectCluster('staging');

    expect(readParam(PARAM.CLUSTER)).toBe('staging');
    expect(get(browser).selectedClusterName).toBe('staging');
    expect(readParam(PARAM.TOPIC)).toBe('orders');
  });

  it('selecting a tab updates state and URL', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    browser.selectTab('content');

    expect(get(browser).activeTab).toBe('content');
    expect(readParam(PARAM.TAB)).toBe('content');
  });
});

describe('command palette entries', () => {
  it('offers every item and every other cluster', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();

    const labels = get(commands).map((command) => command.label);
    expect(labels).toEqual(['Open topic orders', 'Open topic payments', 'Switch to cluster staging']);
    expect(get(commands)[0].group).toBe('Topic');
  });

  it('runs an item command by selecting that item', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();
    await get(commands).find((command) => command.label === 'Open topic payments').run();

    expect(get(browser).selectedName).toBe('payments');
  });

  it('removes its entries on destroy', async () => {
    stubBackend(healthyRoutes());
    browser = createClusterBrowser(config());
    await browser.loadClusters();
    browser.destroy();

    expect(get(commands)).toEqual([]);
  });
});
