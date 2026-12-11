<script>
  import { createEventDispatcher, onDestroy } from 'svelte';
  import { formatDateTime, formatRelativeTime } from './format.js';

  export let clusters = [];
  export let selected = null;
  export let loadingClusters = false;
  export let countLabel = '';
  export let status = null; // { builtAt?, error? } | null

  const RELATIVE_TIME_REFRESH_MS = 30_000;

  const dispatch = createEventDispatcher();

  let now = Date.now();
  const ticker = setInterval(() => (now = Date.now()), RELATIVE_TIME_REFRESH_MS);
  onDestroy(() => clearInterval(ticker));

  $: syncedAgo = status?.builtAt ? formatRelativeTime(status.builtAt, now) : null;
  $: syncHealthy = status && !status.error && syncedAgo;
</script>

<div class="toolbar" role="region" aria-label="Cluster selection and sync status">
  <div class="toolbar-cluster">
    {#if clusters.length > 0}
      <label class="toolbar-label" for="cluster-select">Cluster</label>
      <select
        id="cluster-select"
        name="cluster"
        class="cluster-select"
        value={selected}
        on:change={(e) => dispatch('change', e.target.value)}
      >
        {#each clusters as cluster}
          <option value={cluster}>{cluster}</option>
        {/each}
      </select>
    {:else if !loadingClusters}
      <span class="toolbar-muted">No Kafka clusters configured (kafka.clusters.* is empty)</span>
    {/if}
  </div>

  <div class="toolbar-status" aria-live="polite">
    {#if status}
      <span class="status-count">{countLabel}</span>
      {#if syncedAgo}
        <span class="toolbar-muted sync-time" title={formatDateTime(status.builtAt)}>
          {#if syncHealthy}<span class="live-dot" aria-hidden="true"></span>{/if}
          Synced {syncedAgo}
        </span>
      {/if}
      {#if status.error}
        <span class="status-chip error">Sync failed: {status.error}</span>
      {/if}
    {/if}
  </div>
</div>

<style>
  .toolbar {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 16px;
    padding: 10px 20px;
    border-bottom: 1px solid var(--color-border);
    background: var(--color-surface);
    box-shadow: var(--highlight-top);
    flex-shrink: 0;
  }

  .toolbar-cluster {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  .toolbar-label {
    font-size: 11px;
    font-weight: 600;
    text-transform: uppercase;
    letter-spacing: 0.08em;
    color: var(--color-text-muted);
  }

  .cluster-select {
    background-color: var(--color-surface-sunken);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-sm);
    color: var(--color-accent);
    font-family: var(--font-mono);
    font-size: 12.5px;
    font-weight: 600;
    padding: 5px 10px;
    transition: border-color var(--duration-fast) ease;
  }
  .cluster-select:hover { border-color: var(--color-border-strong); }

  .toolbar-muted {
    font-size: 12px;
    color: var(--color-text-muted);
  }

  .toolbar-status {
    display: flex;
    align-items: center;
    gap: 12px;
    margin-left: auto;
    font-size: 12px;
  }

  .status-count {
    color: var(--color-accent);
    font-weight: 500;
  }

  .sync-time {
    display: inline-flex;
    align-items: center;
    gap: 7px;
  }

  .status-chip {
    padding: 2px 9px;
    border-radius: var(--radius-full);
    font-size: 11px;
    font-weight: 600;
  }
  .status-chip.error {
    background: var(--color-danger-soft);
    color: var(--color-danger);
  }
</style>
