<script>
  import { createEventDispatcher } from 'svelte';

  export let items = []; // string[]
  export let selected = null;
  export let noun = 'items'; // plural, shown in the placeholder and empty state
  export let inputId = 'filter-list-input';
  export let labels = {}; // optional item -> short text shown beside it (e.g. the owning team)

  const dispatch = createEventDispatcher();

  let query = '';

  $: needle = query.trim().toLowerCase();
  $: visible = needle ? items.filter((item) => item.toLowerCase().includes(needle)) : items;
</script>

<div class="filter-list">
  <div class="search">
    <label for={inputId} class="sr-only">Filter {noun}</label>
    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
    <input
      id={inputId}
      type="search"
      name={inputId}
      autocomplete="off"
      spellcheck="false"
      placeholder="Filter {noun}…"
      bind:value={query}
    />
  </div>
  <ul class="rows contain-scroll">
    {#each visible as item (item)}
      <li>
        <button
          type="button"
          class="row"
          class:active={item === selected}
          aria-current={item === selected ? 'true' : undefined}
          title={item}
          on:click={() => dispatch('select', item)}
        ><span class="name">{item}</span>{#if labels[item]}<span class="label" translate="no">{labels[item]}</span>{/if}</button>
      </li>
    {/each}
  </ul>
  <p class="sr-only" aria-live="polite">{visible.length} {noun} shown</p>
  {#if visible.length === 0}
    <div class="empty">No {noun} match “{query}”</div>
  {/if}
</div>

<style>
  .filter-list {
    width: 272px;
    flex-shrink: 0;
    display: flex;
    flex-direction: column;
    min-height: 0;
    border-right: 1px solid var(--color-border);
    background: var(--color-surface);
  }

  .search {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 14px 16px;
    border-bottom: 1px solid var(--color-border);
    flex-shrink: 0;
    color: var(--color-text-muted);
  }

  .search input {
    flex: 1;
    min-width: 0;
    background: var(--color-surface-sunken);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-sm);
    padding: 6px 10px;
    font-size: 12.5px;
    font-family: var(--font-mono);
    color: var(--color-text-primary);
    transition: border-color var(--duration-fast) ease;
  }
  .search input:hover { border-color: var(--color-border-strong); }
  .search input:focus-visible { border-color: var(--color-accent); }

  .rows {
    list-style: none;
    overflow-y: auto;
    flex: 1;
    min-height: 0;
  }

  .rows li {
    content-visibility: auto;
    contain-intrinsic-size: auto 36px;
  }

  .row {
    width: 100%;
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 9px 16px;
    border: none;
    border-left: 2px solid transparent;
    background: none;
    cursor: pointer;
    text-align: left;
    font-family: var(--font-mono);
    font-size: 12.5px;
    font-weight: 500;
    color: var(--color-text-secondary);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    transition: background var(--duration-fast) ease, color var(--duration-fast) ease, border-color var(--duration-fast) ease;
  }
  .name { overflow: hidden; text-overflow: ellipsis; flex: 1; min-width: 0; }
  .label {
    flex-shrink: 0;
    max-width: 45%;
    overflow: hidden;
    text-overflow: ellipsis;
    font-family: var(--font-sans, inherit);
    font-size: 12px;
    font-weight: 400;
    color: var(--color-text-muted);
  }
  .row:hover { background: var(--color-surface-hover); color: var(--color-text-primary); }
  .row.active {
    background: var(--color-accent-light);
    border-left-color: var(--color-accent);
    color: var(--color-accent);
  }
  .row:focus-visible { outline-offset: -2px; }

  .empty {
    padding: 16px;
    font-size: 12.5px;
    color: var(--color-text-muted);
    overflow-wrap: anywhere;
  }

  @media (max-width: 720px) {
    .filter-list { width: 100%; max-height: 40%; border-right: none; border-bottom: 1px solid var(--color-border); }
  }
</style>
