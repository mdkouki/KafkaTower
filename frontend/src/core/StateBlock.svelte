<script>
  import Spinner from './Spinner.svelte';

  export let kind = 'empty'; // 'loading' | 'error' | 'empty'
  export let title = '';
  export let message = '';
  export let inline = false;
  export let onRetry = null;

  const ROLE_BY_KIND = { loading: 'status', error: 'alert' };
</script>

<div class="state-block" class:inline class:error={kind === 'error'} role={ROLE_BY_KIND[kind]}>
  {#if kind === 'loading'}
    <Spinner />
  {:else if kind === 'error'}
    <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
      <circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/>
    </svg>
  {:else}
    <slot name="icon" />
  {/if}
  {#if title}<p class="state-title">{title}</p>{/if}
  {#if message}<p class="state-message">{message}</p>{/if}
  {#if onRetry}<button type="button" class="btn btn-sm btn-outline" on:click={onRetry}>Retry</button>{/if}
</div>

<style>
  .state-block {
    margin: auto;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 10px;
    padding: 32px;
    max-width: 420px;
    text-align: center;
    color: var(--color-text-muted);
    font-size: 13.5px;
    overflow-wrap: anywhere;
  }

  .state-block.error {
    padding: 20px;
    border: 1px solid var(--color-danger-border);
    background: var(--color-danger-soft);
    border-radius: var(--radius-md);
    color: var(--color-danger);
  }

  .state-title {
    font-weight: 600;
    color: var(--color-text-primary);
    font-size: 14px;
  }

  .state-block.error .state-title { color: inherit; }
</style>
