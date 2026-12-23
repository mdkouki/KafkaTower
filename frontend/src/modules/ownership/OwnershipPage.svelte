<script>
  import { onMount } from 'svelte';
  import { authUser } from '../../core/auth.js';
  import PageLayout from '../../core/PageLayout.svelte';
  import StateBlock from '../../core/StateBlock.svelte';
  import TabBar from '../../core/TabBar.svelte';
  import { ownershipApi, ownershipStatus, loadOwnershipStatus } from './ownershipApi.js';
  import TeamsView from './TeamsView.svelte';
  import RequestsView from './RequestsView.svelte';
  import ArchiveView from './ArchiveView.svelte';
  import HistoryView from './HistoryView.svelte';

  let active = 'requests';
  let counters = { pendingNeedsAdmin: 0, waitingForMyTeam: 0 };

  $: isAdmin = $authUser && $authUser.role === 'ADMIN';
  $: badge = isAdmin ? counters.pendingNeedsAdmin : counters.waitingForMyTeam;
  $: tabs = [
    { id: 'teams', label: 'Teams' },
    { id: 'requests', label: badge > 0 ? `Requests (${badge})` : 'Requests' },
    { id: 'archive', label: 'Archive' },
    ...(isAdmin ? [{ id: 'history', label: 'History' }] : []),
  ];

  async function refreshCounters() {
    try {
      counters = await ownershipApi.counters();
    } catch {
      counters = { pendingNeedsAdmin: 0, waitingForMyTeam: 0 };
    }
  }

  onMount(async () => {
    await loadOwnershipStatus();
    if ($ownershipStatus.enabled) await refreshCounters();
  });
</script>

<PageLayout>
  <div class="ownership">
    {#if !$ownershipStatus.loaded}
      <StateBlock kind="loading" message="Loading…" />
    {:else if !$ownershipStatus.enabled}
      <StateBlock kind="empty" title="Topic ownership is switched off" message="An admin can enable it under Settings → Ownership." />
    {:else}
      <TabBar {tabs} {active} label="Ownership views" on:change={(e) => (active = e.detail)} />
      <div class="view" role="tabpanel" id="panel-{active}" aria-labelledby="tab-{active}">
        {#if active === 'teams'}
          <TeamsView {isAdmin} />
        {:else if active === 'requests'}
          <RequestsView {isAdmin} on:changed={refreshCounters} />
        {:else if active === 'archive'}
          <ArchiveView {isAdmin} />
        {:else if active === 'history' && isAdmin}
          <HistoryView />
        {/if}
      </div>
    {/if}
  </div>
</PageLayout>

<style>
  .ownership { display: flex; flex-direction: column; flex: 1; min-width: 0; padding: 12px 20px; gap: 12px; overflow-y: auto; }
  .view { display: flex; flex-direction: column; gap: 12px; }
  .ownership :global(table) { width: 100%; border-collapse: collapse; font-size: 12.5px; }
  .ownership :global(th), .ownership :global(td) { text-align: left; padding: 6px 8px; border-bottom: 1px solid var(--color-border); vertical-align: top; }
  .ownership :global(th) { font-size: 11px; text-transform: uppercase; letter-spacing: 0.04em; color: var(--color-text-secondary); }
  .ownership :global(.toolbar) { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
  .ownership :global(.muted) { color: var(--color-text-muted); }
  .ownership :global(.tag) { display: inline-block; font-size: 11px; padding: 1px 6px; border-radius: 8px; background: var(--color-surface-hover); border: 1px solid var(--color-border); margin-right: 4px; }
  .ownership :global(.tag.warn) { background: var(--color-danger-soft); color: var(--color-danger); border-color: var(--color-danger-border); }
  .ownership :global(.msg) { font-size: 12px; padding: 8px 12px; border-radius: 6px; margin: 0; overflow-wrap: anywhere; }
  .ownership :global(.msg.error) { background: var(--color-danger-soft); color: var(--color-danger); border: 1px solid var(--color-danger-border); }
  .ownership :global(.msg.success) { background: var(--color-success-soft); color: var(--color-success); }
  .ownership :global(input), .ownership :global(select), .ownership :global(textarea) {
    background: var(--color-surface-sunken); border: 1px solid var(--color-border); border-radius: var(--radius-sm);
    padding: 5px 8px; font-size: 12.5px; color: var(--color-text-primary);
  }
  .ownership :global(.field) { display: flex; flex-direction: column; gap: 3px; font-size: 12px; color: var(--color-text-secondary); }
  .ownership :global(.card) { border: 1px solid var(--color-border); border-radius: var(--radius-md); padding: 12px; display: flex; flex-direction: column; gap: 8px; }
  .ownership :global(.row-actions) { display: flex; flex-wrap: wrap; gap: 4px; }
</style>
