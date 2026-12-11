<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { loadSettings, saveSettings } from './settingsApi.js';
  import StateBlock from './StateBlock.svelte';
  import SettingsSaveButton from './SettingsSaveButton.svelte';

  export let busy = false;
  const dispatch = createEventDispatcher();

  let apiKey = '';
  let baseUrl = '';
  let model = '';
  let apiKeyMasked = '';
  $: apiKeySet = !!apiKeyMasked;

  let loading = true;
  let saving = false;
  let error = null;
  let successNote = null;

  onMount(async () => {
    try {
      const data = await loadSettings('/api/admin/llm-settings');
      apiKeyMasked = data.apiKeyMasked;
      baseUrl = data.baseUrl;
      model = data.model;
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
      const body = { baseUrl: baseUrl.trim(), model: model.trim() };
      if (apiKey.trim()) body.apiKey = apiKey.trim();
      const data = await saveSettings('/api/admin/llm-settings', body);
      successNote = data.note;
      if (body.apiKey) { apiKey = ''; apiKeyMasked = '****' + body.apiKey.slice(-4); }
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
    <p class="section-hint">The LLM endpoint used by the AI agents. Saving first checks that the endpoint accepts the key and serves the model, then restarts the application context (a few seconds).</p>

    <div class="field">
      <label for="llm-api-key">API Key</label>
      {#if apiKeySet}<p class="current-value">Current: <code>{apiKeyMasked}</code></p>{/if}
      <input id="llm-api-key" name="llmApiKey" type="password" autocomplete="new-password" spellcheck="false"
        placeholder={apiKeySet ? 'Enter new key to replace…' : 'Enter API key…'} bind:value={apiKey} />
    </div>
    <div class="field">
      <label for="llm-base-url">Base URL</label>
      <input id="llm-base-url" name="llmBaseUrl" type="url" autocomplete="off" spellcheck="false" placeholder="https://api.example.com/v1…" bind:value={baseUrl} />
    </div>
    <div class="field">
      <label for="llm-model">Model</label>
      <input id="llm-model" name="llmModel" type="text" autocomplete="off" spellcheck="false" placeholder="mistral-medium-2508…" bind:value={model} />
    </div>

    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    {#if successNote}<p class="msg success" role="status">{successNote}</p>{/if}

    <SettingsSaveButton {saving} disabled={busy} label="Verify & Save LLM Settings" busyLabel="Verifying…" on:click={handleSave} />
  </div>
{/if}
