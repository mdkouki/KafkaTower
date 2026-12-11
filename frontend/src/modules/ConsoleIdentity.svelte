<script>
  import { createEventDispatcher, onDestroy } from 'svelte';

  export let text;

  const COPIED_FEEDBACK_MS = 1400;

  const dispatch = createEventDispatcher();

  let copied = false;
  let copiedTimeout;

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
    } catch (_) {
      return;
    }
    copied = true;
    clearTimeout(copiedTimeout);
    copiedTimeout = setTimeout(() => (copied = false), COPIED_FEEDBACK_MS);
    dispatch('copied', text);
  }

  onDestroy(() => clearTimeout(copiedTimeout));
</script>

<div class="identity">
  <div class="identity-icon" aria-hidden="true"><slot name="icon" /></div>
  <div class="identity-main">
    <span class="identity-name" translate="no">{text}</span>
    <span class="identity-detail"><slot /></span>
  </div>
  <button type="button" class="copy-btn" class:copied on:click={copy}>
    {#if copied}
      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true"><polyline points="20 6 9 17 4 12"/></svg>
      Copied
    {:else}
      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/></svg>
      Copy
    {/if}
  </button>
  <span class="sr-only" aria-live="polite">{copied ? `Copied ${text} to clipboard` : ''}</span>
</div>

<style>
  .identity {
    position: relative;
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 12px 16px;
    background: var(--color-surface-sunken);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    box-shadow: var(--highlight-top);
    flex-wrap: wrap;
  }

  .identity::before,
  .identity::after {
    content: '';
    position: absolute;
    width: 12px;
    height: 12px;
    border: 1px solid color-mix(in srgb, var(--color-accent) 60%, transparent);
    pointer-events: none;
  }
  .identity::before {
    top: -1px;
    left: -1px;
    border-right: none;
    border-bottom: none;
    border-top-left-radius: var(--radius-md);
  }
  .identity::after {
    right: -1px;
    bottom: -1px;
    border-left: none;
    border-top: none;
    border-bottom-right-radius: var(--radius-md);
  }

  .identity-icon {
    width: 34px;
    height: 34px;
    border-radius: var(--radius-md);
    background: var(--color-accent-light);
    color: var(--color-accent);
    display: flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
  }

  .identity-main {
    display: flex;
    flex-direction: column;
    min-width: 0;
    flex: 1;
  }

  .identity-name {
    font-family: var(--font-mono);
    font-size: 15px;
    font-weight: 600;
    color: var(--color-text-primary);
    overflow-wrap: anywhere;
  }

  .identity-detail {
    font-size: 12px;
    color: var(--color-text-secondary);
    letter-spacing: 0.04em;
    text-transform: uppercase;
    overflow-wrap: anywhere;
  }

  .copy-btn {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 7px 12px;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-sm);
    background: var(--color-surface);
    color: var(--color-text-secondary);
    font-size: 12px;
    font-weight: 500;
    cursor: pointer;
    flex-shrink: 0;
    transition: background var(--duration-fast) ease, color var(--duration-fast) ease, border-color var(--duration-fast) ease;
  }
  .copy-btn:hover { background: var(--color-surface-hover); color: var(--color-text-primary); }
  .copy-btn.copied { color: var(--color-success); border-color: var(--color-success); }

  @media (max-width: 640px) {
    .identity { padding: 10px 12px; }
    .identity-name { font-size: 13px; }
  }
</style>
