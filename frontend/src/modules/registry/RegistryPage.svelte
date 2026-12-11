<script>
  import { onDestroy, onMount } from 'svelte';
  import { createClusterBrowser } from '../../core/clusterBrowser.js';
  import { PARAM } from '../../core/urlState.js';
  import ClusterToolbar from '../../core/ClusterToolbar.svelte';
  import FilterList from '../../core/FilterList.svelte';
  import PageLayout from '../../core/PageLayout.svelte';
  import SplitView from '../../core/SplitView.svelte';
  import StateBlock from '../../core/StateBlock.svelte';
  import TabBar from '../../core/TabBar.svelte';
  import TabPanel from '../../core/TabPanel.svelte';
  import GroupStatePopup from './GroupStatePopup.svelte';
  import HudCore from './HudCore.svelte';
  import DependencyGraph from './DependencyGraph.svelte';

  const TAB_DETAILS = 'details';
  const TAB_DEPENDENCIES = 'dependencies';
  const TABS = [
    { id: TAB_DETAILS, label: 'Details' },
    { id: TAB_DEPENDENCIES, label: 'Dependencies' }
  ];

  const clusterBrowser = createClusterBrowser({
    commandSource: 'registry',
    itemNoun: 'principal',
    selectionParam: PARAM.PRINCIPAL,
    endpoints: {
      list: '/api/registry/acl-users',
      status: '/api/registry/acl-users/status',
      detail: '/api/registry/acl-users/detail',
      detailParam: 'principal'
    },
    nameOf: (user) => user.principal,
    tabIds: TABS.map((tab) => tab.id)
  });

  $: ({
    clusters, selectedClusterName, loadingClusters, clustersError,
    items, itemNames, loadingItems, itemsError, status,
    selectedName, detail, loadingDetail, detailError, activeTab
  } = $clusterBrowser);
  $: countLabel = `${items.length} ${items.length === 1 ? 'identity' : 'identities'} tracked`;

  let openGroupPopup = null; // { group } | null
  let announcement = '';

  onMount(clusterBrowser.loadClusters);
  onDestroy(clusterBrowser.destroy);

  function handleViewGroup(event) {
    openGroupPopup = { group: event.detail };
  }

  function handleCopied(event) {
    announcement = `Copied ${event.detail} to clipboard`;
  }
</script>

<PageLayout>
  <ClusterToolbar
    slot="toolbar"
    {clusters}
    selected={selectedClusterName}
    {loadingClusters}
    {countLabel}
    {status}
    on:change={(e) => clusterBrowser.selectCluster(e.detail)}
  />

  {#if loadingClusters}
    <StateBlock kind="loading" message="Loading clusters…" />
  {:else if clustersError}
    <StateBlock kind="error" title="Could not load clusters" message={clustersError} onRetry={clusterBrowser.loadClusters} />
  {:else if clusters.length === 0}
    <StateBlock kind="empty" title="No clusters configured" message="Add an entry under kafka.clusters in application.yml">
      <svg slot="icon" width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.2" aria-hidden="true">
        <ellipse cx="12" cy="5" rx="9" ry="3"/>
        <path d="M3 5v14c0 1.66 4.03 3 9 3s9-1.34 9-3V5"/>
        <path d="M3 12c0 1.66 4.03 3 9 3s9-1.34 9-3"/>
      </svg>
    </StateBlock>
  {:else if loadingItems}
    <StateBlock kind="loading" message="Loading ACL graph…" />
  {:else if itemsError}
    <StateBlock kind="error" title="Could not load ACL users" message={itemsError} onRetry={clusterBrowser.loadItems} />
  {:else if items.length === 0}
    <StateBlock kind="empty" title="No ACL bindings found" message="Either this cluster has no ACLs, or the periodic refresh job hasn't run yet">
      <svg slot="icon" width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.2" aria-hidden="true">
        <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>
      </svg>
    </StateBlock>
  {:else}
    <SplitView>
      <FilterList
        slot="list"
        items={itemNames}
        selected={selectedName}
        noun="principals"
        inputId="principal-filter"
        on:select={(e) => clusterBrowser.selectItem(e.detail)}
      />

      {#if selectedName}
        <TabBar tabs={TABS} active={activeTab} label="Principal views" on:change={(e) => clusterBrowser.selectTab(e.detail)} />
      {/if}
      {#if activeTab === TAB_DEPENDENCIES && selectedName}
        <TabPanel id={TAB_DEPENDENCIES}>
          {#key selectedName}
            <DependencyGraph clusterName={selectedClusterName} principal={selectedName} on:select={(e) => clusterBrowser.selectItem(e.detail)} />
          {/key}
        </TabPanel>
      {:else}
        <TabPanel id={TAB_DETAILS}>
          {#if loadingDetail}
            <StateBlock inline kind="loading" message="Loading details…" />
          {:else if detailError}
            <StateBlock inline kind="error" title="Could not load details" message={detailError} onRetry={() => clusterBrowser.selectItem(selectedName)} />
          {:else if detail}
            <HudCore {detail} clusterName={selectedClusterName} on:viewgroup={handleViewGroup} on:copied={handleCopied} />
          {/if}
        </TabPanel>
      {/if}
    </SplitView>
  {/if}
</PageLayout>

{#if openGroupPopup}
  <GroupStatePopup
    group={openGroupPopup.group}
    clusterName={selectedClusterName}
    on:close={() => (openGroupPopup = null)}
  />
{/if}

<div class="sr-only" aria-live="polite">{announcement}</div>
