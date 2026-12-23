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
  import TopicDetailPanel from './TopicDetailPanel.svelte';
  import TopicContent from './TopicContent.svelte';
  import { ownershipApi, ownershipStatus, loadOwnershipStatus } from '../ownership/ownershipApi.js';
  import { matchesOwnerFilter, ownerText } from '../ownership/ownershipFormat.js';

  const TAB_DETAILS = 'details';
  const TAB_CONTENT = 'content';
  const TABS = [
    { id: TAB_DETAILS, label: 'Details' },
    { id: TAB_CONTENT, label: 'Content' }
  ];

  const clusterBrowser = createClusterBrowser({
    commandSource: 'topics',
    itemNoun: 'topic',
    selectionParam: PARAM.TOPIC,
    endpoints: {
      list: '/api/topics',
      status: '/api/topics/status',
      detail: '/api/topics/detail',
      detailParam: 'topic'
    },
    nameOf: (topic) => topic.name,
    tabIds: TABS.map((tab) => tab.id)
  });

  $: ({
    clusters, selectedClusterName, loadingClusters, clustersError,
    items, itemNames, loadingItems, itemsError, status,
    selectedName, detail, loadingDetail, detailError, activeTab
  } = $clusterBrowser);
  $: countLabel = `${items.length} ${items.length === 1 ? 'topic' : 'topics'} tracked`;

  // Owner column and filter: only while the optional topic ownership feature is on.
  let owners = {};
  let teamOptions = [];
  let myTeamIds = [];
  let ownerFilter = 'all';
  let ownersForCluster = null;

  $: ownershipOn = $ownershipStatus.enabled;
  $: if (ownershipOn && selectedClusterName && selectedClusterName !== ownersForCluster) loadOwners(selectedClusterName);
  $: ownerLabels = ownershipOn ? Object.fromEntries(itemNames.map((n) => [n, ownerText(owners[n])])) : {};
  $: visibleNames = ownershipOn ? itemNames.filter((n) => matchesOwnerFilter(owners[n], ownerFilter, myTeamIds)) : itemNames;
  $: selectedOwner = ownershipOn && selectedName ? owners[selectedName] : undefined;

  async function loadOwners(cluster) {
    ownersForCluster = cluster;
    try {
      const [list, options, mine] = await Promise.all([
        ownershipApi.owners(cluster), ownershipApi.teamOptions(), ownershipApi.myTeams(),
      ]);
      owners = Object.fromEntries(list.map((o) => [o.topic, o]));
      teamOptions = options;
      myTeamIds = mine.map((t) => t.id);
    } catch {
      owners = {};
    }
  }

  onMount(() => {
    loadOwnershipStatus();
    clusterBrowser.loadClusters();
  });
  onDestroy(clusterBrowser.destroy);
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
    <StateBlock kind="loading" message="Loading topic graph…" />
  {:else if itemsError}
    <StateBlock kind="error" title="Could not load topics" message={itemsError} onRetry={clusterBrowser.loadItems} />
  {:else if items.length === 0}
    <StateBlock kind="empty" title="No topics found" message="Either this cluster has no topics, or the periodic refresh job hasn't run yet">
      <svg slot="icon" width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.2" aria-hidden="true">
        <path d="M4 4h16v4H4z"/><path d="M4 12h10"/><path d="M4 18h16"/>
      </svg>
    </StateBlock>
  {:else}
    <SplitView>
      <div slot="list" class="list-with-owner-filter">
      {#if ownershipOn}
        <label class="owner-filter">Owner
          <select name="ownerFilter" bind:value={ownerFilter}>
            <option value="all">All topics</option>
            <option value="mine">My teams</option>
            <option value="none">No owner</option>
            {#each teamOptions as team (team.id)}<option value={String(team.id)}>{team.name}</option>{/each}
          </select>
        </label>
      {/if}
      <FilterList
        items={visibleNames}
        labels={ownerLabels}
        selected={selectedName}
        noun="topics"
        inputId="topic-filter"
        on:select={(e) => clusterBrowser.selectItem(e.detail)}
      />
      </div>

      {#if selectedName}
        <TabBar tabs={TABS} active={activeTab} label="Topic views" on:change={(e) => clusterBrowser.selectTab(e.detail)} />
      {/if}
      {#if activeTab === TAB_CONTENT && detail}
        <TabPanel id={TAB_CONTENT}>
          {#key detail.name}
            <TopicContent clusterName={selectedClusterName} topic={detail.name} partitionCount={detail.partitionCount} />
          {/key}
        </TabPanel>
      {:else}
        <TabPanel id={TAB_DETAILS}>
          {#if loadingDetail}
            <StateBlock inline kind="loading" message="Loading details…" />
          {:else if detailError}
            <StateBlock inline kind="error" title="Could not load details" message={detailError} onRetry={() => clusterBrowser.selectItem(selectedName)} />
          {:else if detail}
            <TopicDetailPanel {detail} clusterName={selectedClusterName} ownerName={ownershipOn ? ownerText(selectedOwner) : null} />
          {/if}
        </TabPanel>
      {/if}
    </SplitView>
  {/if}
</PageLayout>

<style>
  .list-with-owner-filter { display: flex; flex-direction: column; min-height: 0; flex-shrink: 0; }
  .list-with-owner-filter :global(.filter-list) { flex: 1; }
  .owner-filter {
    display: flex; align-items: center; gap: 8px; padding: 8px 16px; font-size: 12px;
    color: var(--color-text-secondary); border-right: 1px solid var(--color-border); background: var(--color-surface);
  }
  .owner-filter select {
    flex: 1; min-width: 0; background: var(--color-surface-sunken); border: 1px solid var(--color-border);
    border-radius: var(--radius-sm); padding: 4px 8px; font-size: 12px; color: var(--color-text-primary);
  }
</style>
