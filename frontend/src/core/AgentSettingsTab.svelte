<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { loadSettings, saveSettings } from './settingsApi.js';
  import StateBlock from './StateBlock.svelte';
  import SettingsSaveButton from './SettingsSaveButton.svelte';

  export let busy = false;
  const dispatch = createEventDispatcher();

  const URL = '/api/admin/settings/agent';
  let maxRounds = 2;
  let slowCallWarningMs = 15000;

  let loading = true;
  let saving = false;
  let error = null;
  let successNote = null;

  onMount(async () => {
    try {
      const data = await loadSettings(URL);
      maxRounds = data.maxRounds;
      slowCallWarningMs = data.slowCallWarningMs;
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
      const data = await saveSettings(URL, {
        maxRounds: Number(maxRounds), slowCallWarningMs: Number(slowCallWarningMs),
      });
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
    <p class="section-hint">Tuning of the investigation agents. Saving restarts the application context.</p>

    <div class="field">
      <label for="a-rounds">Max review rounds (1–10)</label>
      <input id="a-rounds" name="maxRounds" type="number" inputmode="numeric" autocomplete="off" min="1" max="10" bind:value={maxRounds} />
    </div>
    <div class="field">
      <label for="a-slow">Slow LLM call warning (ms)</label>
      <input id="a-slow" name="slowCallWarningMs" type="number" inputmode="numeric" autocomplete="off" min="1" bind:value={slowCallWarningMs} />
    </div>

    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    {#if successNote}<p class="msg success" role="status">{successNote}</p>{/if}

    <SettingsSaveButton {saving} disabled={busy} label="Save Agent Settings" busyLabel="Saving…" on:click={handleSave} />
  </div>
{/if}
