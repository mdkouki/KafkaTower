<script>
  import { onMount } from 'svelte';
  import { authUser } from '../../core/auth.js';
  import PageLayout from '../../core/PageLayout.svelte';
  import StateBlock from '../../core/StateBlock.svelte';
  import { tabKeys } from '../../core/tabKeys.js';
  import { ownershipApi, ownershipStatus, loadOwnershipStatus } from './ownershipApi.js';
  import TeamsView from './TeamsView.svelte';
  import RequestsView from './RequestsView.svelte';
  import ArchiveView from './ArchiveView.svelte';
  import HistoryView from './HistoryView.svelte';

  let active = 'requests';
  let creating = false;
  let counters = { pendingNeedsAdmin: 0, waitingForMyTeam: 0 };

  $: isAdmin = $authUser && $authUser.role === 'ADMIN';
  $: badge = isAdmin ? counters.pendingNeedsAdmin : counters.waitingForMyTeam;
  $: tabs = [
    { id: 'teams', label: 'Teams' },
    { id: 'requests', label: 'Requests', count: badge },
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

  function fileRequest() {
    active = 'requests';
    creating = true;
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
      <header class="own-header">
        <div>
          <h2 class="own-title">Topic ownership</h2>
          <p class="own-subtitle">Which team owns which topic, and the requests to change that.</p>
        </div>
        <button type="button" class="btn btn-sm btn-primary" on:click={fileRequest}>New request</button>
      </header>
      <div role="tablist" aria-label="Ownership views" class="own-nav" use:tabKeys>
        {#each tabs as t (t.id)}
          <button type="button" role="tab" id="tab-{t.id}" aria-selected={active === t.id} aria-controls="panel-{t.id}"
                  tabindex={active === t.id ? 0 : -1} class="own-nav-item" class:active={active === t.id}
                  on:click={() => (active = t.id)}>
            {t.label}
            {#if t.count > 0}<span class="own-count" aria-label="{t.count} pending">{t.count}</span>{/if}
          </button>
        {/each}
      </div>
      <div class="view" role="tabpanel" id="panel-{active}" aria-labelledby="tab-{active}">
        {#if active === 'teams'}
          <TeamsView {isAdmin} />
        {:else if active === 'requests'}
          <RequestsView {isAdmin} bind:creating on:changed={refreshCounters} />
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
  .ownership { display: flex; flex-direction: column; flex: 1; min-width: 0; padding: 20px 28px; gap: 16px; overflow-y: auto; }
  .own-header { display: flex; align-items: center; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
  .own-title { margin: 0; font-size: 18px; font-weight: 650; color: var(--color-text-primary); }
  .own-subtitle { margin: 2px 0 0; font-size: 12.5px; color: var(--color-text-muted); }
  .own-nav { display: inline-flex; align-self: flex-start; gap: 2px; padding: 3px; background: var(--color-surface-sunken); border: 1px solid var(--color-border); border-radius: var(--radius-md); }
  .own-nav-item { display: inline-flex; align-items: center; gap: 6px; padding: 5px 14px; font-size: 13px; font-weight: 500; color: var(--color-text-secondary); background: transparent; border: 0; border-radius: var(--radius-sm); cursor: pointer; }
  .own-nav-item:hover { color: var(--color-text-primary); background: var(--color-surface-hover); }
  .own-nav-item.active { color: var(--color-text-primary); background: var(--color-surface-raised); box-shadow: 0 0 0 1px var(--color-border-strong); }
  .own-count { min-width: 18px; padding: 0 6px; font-size: 12px; font-weight: 600; line-height: 18px; text-align: center; color: var(--color-on-accent); background: var(--color-accent); border-radius: var(--radius-full); }
  .view { display: flex; flex-direction: column; gap: 14px; }

  .ownership :global(.own-table-wrap) { overflow-x: auto; border: 1px solid var(--color-border); border-radius: var(--radius-md); background: var(--color-surface); }
  .ownership :global(table) { width: 100%; border-collapse: collapse; font-size: 12.5px; }
  .ownership :global(th), .ownership :global(td) { text-align: left; padding: 9px 12px; border-bottom: 1px solid var(--color-border); vertical-align: top; }
  .ownership :global(tbody tr:last-child td) { border-bottom: 0; }
  .ownership :global(tbody tr:hover) { background: var(--color-surface-hover); }
  .ownership :global(th) { font-size: 12px; font-weight: 600; text-transform: uppercase; letter-spacing: 0.05em; color: var(--color-text-secondary); background: var(--color-surface-sunken); white-space: nowrap; }
  .ownership :global(.toolbar) { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
  .ownership :global(.toolbar.own-spread) { justify-content: space-between; }
  .ownership :global(.muted) { color: var(--color-text-muted); font-size: 12px; }
  .ownership :global(.own-topic) { font-family: var(--font-mono); font-size: 12px; color: var(--color-text-primary); }

  .ownership :global(.tag), .ownership :global(.own-chip) { display: inline-flex; align-items: center; gap: 4px; font-size: 12px; padding: 1px 8px; border-radius: var(--radius-full); background: var(--color-surface-hover); color: var(--color-text-secondary); border: 1px solid var(--color-border); margin-right: 4px; white-space: nowrap; }
  .ownership :global(.own-chip.team) { color: var(--color-accent); background: var(--color-accent-light); border-color: transparent; font-weight: 600; }
  .ownership :global(.tag.warn) { background: var(--color-warning-soft); color: var(--color-warning); border-color: transparent; font-weight: 600; }

  .ownership :global(.own-badge) { display: inline-block; padding: 1px 9px; font-size: 12px; font-weight: 600; text-transform: capitalize; border-radius: var(--radius-full); background: var(--color-surface-hover); color: var(--color-text-secondary); }
  .ownership :global(.own-badge.pending) { background: var(--color-warning-soft); color: var(--color-warning); }
  .ownership :global(.own-badge.approved) { background: var(--color-success-soft); color: var(--color-success); }
  .ownership :global(.own-badge.rejected) { background: var(--color-danger-soft); color: var(--color-danger); }
  .ownership :global(.own-badge.superseded), .ownership :global(.own-badge.withdrawn) { background: var(--color-surface-hover); color: var(--color-text-muted); text-decoration: line-through; }
  .ownership :global(.own-badge.aged)::before { content: '⚠ '; }
  .ownership :global(.own-badge.aged) { background: var(--color-danger-soft); color: var(--color-danger); box-shadow: inset 0 0 0 1px var(--color-danger-border); }
  .ownership :global(tr.own-aged td:first-child) { box-shadow: inset 3px 0 0 var(--color-danger); }

  .ownership :global(.msg) { font-size: 12.5px; padding: 9px 12px; border-radius: var(--radius-sm); margin: 0; overflow-wrap: anywhere; }
  .ownership :global(.msg.error) { background: var(--color-danger-soft); color: var(--color-danger); border: 1px solid var(--color-danger-border); }
  .ownership :global(.msg.success) { background: var(--color-success-soft); color: var(--color-success); }
  .ownership :global(input), .ownership :global(select), .ownership :global(textarea) {
    background: var(--color-surface-sunken); border: 1px solid var(--color-border); border-radius: var(--radius-sm);
    padding: 6px 9px; font-size: 12.5px; color: var(--color-text-primary);
  }
  .ownership :global(input[type='checkbox']) { padding: 0; }
  .ownership :global(.field) { display: flex; flex-direction: column; gap: 4px; font-size: 12px; font-weight: 500; color: var(--color-text-secondary); }
  .ownership :global(.card) { border: 1px solid var(--color-border); border-radius: var(--radius-md); padding: 16px; display: flex; flex-direction: column; gap: 12px; background: var(--color-surface); }
  .ownership :global(.card h4) { margin: 0; font-size: 13px; font-weight: 600; }
  .ownership :global(.row-actions) { display: flex; flex-wrap: wrap; gap: 4px; }
  .ownership :global(.own-empty) { border: 1px dashed var(--color-border-strong); border-radius: var(--radius-md); padding: 12px; }
  .ownership :global(.own-hint) { margin: 0; font-size: 12px; color: var(--color-text-muted); }
</style>
