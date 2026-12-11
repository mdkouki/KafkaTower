<script>
  import Spinner from './Spinner.svelte';

  export let saving = false;
  export let disabled = false;
  export let label;
  export let busyLabel = 'Saving…';
</script>

<div class="actions">
  <button type="button" class="btn-save" on:click disabled={saving || disabled}>
    {#if saving}<Spinner size={14} />{/if}
    {saving ? busyLabel : label}
  </button>
</div>
