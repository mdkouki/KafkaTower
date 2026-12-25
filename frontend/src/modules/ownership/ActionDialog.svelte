<script>
  import { createEventDispatcher } from 'svelte';
  import { modal } from '../../core/modal.js';

  export let title;
  export let confirmLabel = 'Confirm';
  export let commentLabel = 'Comment';
  export let commentRequired = false;
  export let showComment = true;
  export let busy = false;
  export let confirmDisabled = false;
  export let error = null;

  const dispatch = createEventDispatcher();
  let comment = '';

  $: blocked = busy || confirmDisabled || (commentRequired && comment.trim() === '');
</script>

<div class="overlay" role="presentation" on:click|self={() => dispatch('cancel')}>
  <div class="dialog" role="dialog" aria-modal="true" aria-label={title} use:modal={() => dispatch('cancel')}>
    <h3>{title}</h3>
    <div class="body"><slot /></div>
    {#if showComment}
      <div class="field">
        <label for="action-comment">{commentLabel}{commentRequired ? ' (required)' : ' (optional)'}</label>
        <textarea id="action-comment" name="comment" rows="3" maxlength="1000" bind:value={comment}></textarea>
      </div>
    {/if}
    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    <div class="buttons">
      <button type="button" class="btn btn-sm btn-ghost" on:click={() => dispatch('cancel')}>Cancel</button>
      <button type="button" class="btn btn-sm btn-primary" disabled={blocked} on:click={() => dispatch('confirm', comment.trim())}>{confirmLabel}</button>
    </div>
  </div>
</div>

<style>
  .overlay { position: fixed; inset: 0; background: var(--scrim); z-index: var(--z-overlay); display: flex; align-items: center; justify-content: center; }
  .dialog {
    background: var(--color-surface); border: 1px solid var(--color-border-strong); border-radius: var(--radius-lg);
    box-shadow: 0 18px 48px var(--scrim);
    padding: 0; width: min(560px, 94vw); max-height: 90dvh; overflow-y: auto; display: flex; flex-direction: column;
  }
  h3 { margin: 0; padding: 16px 20px; font-size: 15px; font-weight: 600; border-bottom: 1px solid var(--color-border); }
  .body { padding: 16px 20px; display: flex; flex-direction: column; gap: 12px; font-size: 13px; color: var(--color-text-primary); }
  .body :global(p) { margin: 0; }
  .body :global(ul) { margin: 0; padding-left: 18px; font-size: 12.5px; color: var(--color-text-secondary); }
  .field { display: flex; flex-direction: column; gap: 4px; font-size: 12px; font-weight: 500; color: var(--color-text-secondary); padding: 0 20px; }
  textarea { background: var(--color-surface-sunken); border: 1px solid var(--color-border); border-radius: var(--radius-sm); padding: 8px; font-size: 13px; color: var(--color-text-primary); resize: vertical; }
  .msg.error { background: var(--color-danger-soft); color: var(--color-danger); border: 1px solid var(--color-danger-border); border-radius: var(--radius-sm); padding: 8px 12px; margin: 12px 20px 0; font-size: 12.5px; }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; padding: 14px 20px; margin-top: 12px; border-top: 1px solid var(--color-border); background: var(--color-surface-sunken); border-radius: 0 0 var(--radius-lg) var(--radius-lg); }
</style>
