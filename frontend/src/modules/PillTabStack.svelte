<script>
  import { createEventDispatcher } from 'svelte';
  import { tabKeys } from '../core/tabKeys.js';
  import { formatNumber } from '../core/format.js';

  export let tabs; // [{ id, label, color, count? }]
  export let active; // id of the selected tab
  export let label;

  const dispatch = createEventDispatcher();
</script>

<div class="tabs" role="tablist" aria-label={label} use:tabKeys>
  {#each tabs as tab (tab.id)}
    <button
      type="button"
      role="tab"
      id="tab-{tab.id}"
      aria-selected={tab.id === active}
      aria-controls="panel-{tab.id}"
      tabindex={tab.id === active ? 0 : -1}
      class="tab"
      class:active={tab.id === active}
      style="--tab-color: {tab.color}"
      on:click={() => dispatch('change', tab.id)}
    >
      {tab.label}
      {#if tab.count !== undefined}<span class="tab-count">{formatNumber(tab.count)}</span>{/if}
    </button>
  {/each}
</div>

<!-- Only the active card is visible. The others stay mounted (so switching is instant and
     keeps scroll and copy state) but are hidden and inert, not peeking out behind it. -->
<div class="stack">
  {#each tabs as tab (tab.id)}
    <div
      class="stack-card"
      class:front={tab.id === active}
      role="tabpanel"
      id="panel-{tab.id}"
      aria-labelledby="tab-{tab.id}"
      inert={tab.id !== active}
    >
      <slot {tab} />
    </div>
  {/each}
</div>

<style>
  .tabs {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
  }

  .tab {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 7px 14px;
    background: var(--color-surface-sunken);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-full);
    color: var(--color-text-secondary);
    font-size: 12.5px;
    font-weight: 500;
    cursor: pointer;
    transition: background var(--duration-fast) ease, border-color var(--duration-fast) ease, color var(--duration-fast) ease, box-shadow var(--duration-fast) ease;
  }
  .tab:hover { border-color: var(--tab-color); color: var(--color-text-primary); }
  .tab.active {
    background: color-mix(in srgb, var(--tab-color) 14%, var(--color-surface-sunken));
    border-color: var(--tab-color);
    color: var(--color-text-primary);
    box-shadow: 0 0 0 1px color-mix(in srgb, var(--tab-color) 35%, transparent),
                0 0 18px -6px color-mix(in srgb, var(--tab-color) 55%, transparent);
  }

  .tab-count {
    font-family: var(--font-mono);
    font-size: 12px;
  }

  .stack {
    position: relative;
    height: clamp(280px, 52dvh, 520px);
  }

  .stack-card {
    position: absolute;
    inset: 0;
    opacity: 0;
    transition: opacity var(--duration-base) ease;
  }
  .stack-card:not(.front) { pointer-events: none; }
  .stack-card.front { opacity: 1; }
  .stack-card :global(.panel) { height: 100%; }

  @media (prefers-reduced-motion: reduce) {
    .stack-card { transition: none; }
  }
</style>
