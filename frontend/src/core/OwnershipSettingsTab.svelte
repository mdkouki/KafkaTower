<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { loadSettings, saveSettings } from './settingsApi.js';
  import StateBlock from './StateBlock.svelte';
  import SettingsSaveButton from './SettingsSaveButton.svelte';

  export let busy = false;
  const dispatch = createEventDispatcher();

  const URL = '/api/admin/settings/topic-ownership';
  let enabled = false;

  let loading = true;
  let saving = false;
  let error = null;
  let successNote = null;

  onMount(async () => {
    try {
      enabled = (await loadSettings(URL)).enabled;
    } catch (e) {
      error = e.message;
    } finally {
      loading = false;
    }
  });

  async function handleSave() {
    saving = true;
    error = null;
    successNote = null;
    try {
      const data = await saveSettings(URL, { enabled });
      successNote = data.note;
      if (data.restarting) dispatch('restart');
    } catch (e) {
      error = e.message;
    } finally {
      saving = false;
    }
  }
</script>

{#if loading}
  <StateBlock kind="loading" title="Loading settings…" inline />
{:else}
  <div class="settings-form own-settings">
    <p class="section-hint">
      Assigns each Kafka topic to at most one team and lets teams request to take or hand over topics; admins decide.
      Ownership is informational: it is shown and searchable and grants or restricts nothing. Switching it off keeps all
      data; switching it on again restores it. Saving restarts the application context.
    </p>

    <label class="enable-row own-toggle" class:on={enabled}>
      <input type="checkbox" name="topicOwnershipEnabled" bind:checked={enabled} />
      <span class="own-toggle-text">
        <strong>Enable topic ownership</strong>
        <span class="own-toggle-state">{enabled ? 'On: teams, requests and owners are available.' : 'Off: the Ownership screens are hidden; data is kept.'}</span>
      </span>
      <span class="own-pill" class:on={enabled}>{enabled ? 'Enabled' : 'Disabled'}</span>
    </label>

    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    {#if successNote}<p class="msg success" role="status">{successNote}</p>{/if}

    <SettingsSaveButton {saving} disabled={busy} label="Save Ownership Settings" busyLabel="Saving…" on:click={handleSave} />
  </div>
{/if}

<style>
  .own-toggle { display: flex; align-items: center; gap: 12px; padding: 14px 16px; border: 1px solid var(--color-border); border-radius: var(--radius-md); background: var(--color-surface); cursor: pointer; }
  .own-toggle.on { border-color: var(--color-accent); background: var(--color-accent-light); }
  .own-toggle-text { display: flex; flex-direction: column; gap: 2px; flex: 1; }
  .own-toggle-state { font-size: 12px; color: var(--color-text-muted); }
  .own-pill { padding: 2px 10px; font-size: 12px; font-weight: 600; border-radius: var(--radius-full); background: var(--color-surface-hover); color: var(--color-text-secondary); }
  .own-pill.on { background: var(--color-success-soft); color: var(--color-success); }
  .own-settings :global(.msg) { padding: 9px 12px; border-radius: var(--radius-sm); }
</style>
