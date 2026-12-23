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
    <slot />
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
    background: var(--color-surface); border: 1px solid var(--color-border); border-radius: var(--radius-md);
    padding: 20px; width: min(520px, 94vw); max-height: 90dvh; overflow-y: auto; display: flex; flex-direction: column; gap: 12px;
  }
  h3 { margin: 0; font-size: 15px; font-weight: 600; }
  .field { display: flex; flex-direction: column; gap: 4px; font-size: 12px; color: var(--color-text-secondary); }
  textarea { background: var(--color-surface-sunken); border: 1px solid var(--color-border); border-radius: var(--radius-sm); padding: 8px; font-size: 13px; color: var(--color-text-primary); }
  .buttons { display: flex; justify-content: flex-end; gap: 8px; }
  .msg.error { background: var(--color-danger-soft); color: var(--color-danger); border: 1px solid var(--color-danger-border); border-radius: 6px; padding: 8px 12px; margin: 0; font-size: 12px; }
</style>
