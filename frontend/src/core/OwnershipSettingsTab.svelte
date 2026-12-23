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
  <div class="settings-form">
    <p class="section-hint">
      Assigns each Kafka topic to at most one team and lets teams request to take or hand over topics; admins decide.
      Ownership is informational: it is shown and searchable and grants or restricts nothing. Switching it off keeps all
      data; switching it on again restores it. Saving restarts the application context.
    </p>

    <label class="enable-row">
      <input type="checkbox" name="topicOwnershipEnabled" bind:checked={enabled} />
      <span>Enable topic ownership</span>
    </label>

    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    {#if successNote}<p class="msg success" role="status">{successNote}</p>{/if}

    <SettingsSaveButton {saving} disabled={busy} label="Save Ownership Settings" busyLabel="Saving…" on:click={handleSave} />
  </div>
{/if}
