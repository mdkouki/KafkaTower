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

  onMount(clusterBrowser.loadClusters);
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
      <FilterList
        slot="list"
        items={itemNames}
        selected={selectedName}
        noun="topics"
        inputId="topic-filter"
        on:select={(e) => clusterBrowser.selectItem(e.detail)}
      />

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
            <TopicDetailPanel {detail} clusterName={selectedClusterName} />
          {/if}
        </TabPanel>
      {/if}
    </SplitView>
  {/if}
</PageLayout>
