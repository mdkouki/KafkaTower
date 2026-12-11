<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { loadSettings, saveSettings } from './settingsApi.js';
  import StateBlock from './StateBlock.svelte';
  import SettingsSaveButton from './SettingsSaveButton.svelte';

  export let busy = false;
  const dispatch = createEventDispatcher();

  const URL = '/api/admin/settings/tracing';
  let endpoint = '';
  let authHeader = '';
  let authHeaderSet = false;
  let clearAuthHeader = false;

  let loading = true;
  let saving = false;
  let error = null;
  let successNote = null;

  onMount(async () => {
    try {
      const data = await loadSettings(URL);
      endpoint = data.endpoint;
      authHeaderSet = data.authHeaderSet;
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
        endpoint: endpoint.trim(), authHeader: authHeader.trim(), clearAuthHeader,
      });
      successNote = data.note;
      authHeaderSet = clearAuthHeader ? false : authHeaderSet || !!authHeader.trim();
      authHeader = ''; clearAuthHeader = false;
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
    <p class="section-hint">Where traces are exported (OTLP over HTTP). Saving first connects to the endpoint, then restarts the application context.</p>

    <div class="field">
      <label for="t-endpoint">OTLP endpoint</label>
      <input id="t-endpoint" name="otlpEndpoint" type="url" autocomplete="off" spellcheck="false" placeholder="http://localhost:4318/v1/traces…" bind:value={endpoint} />
    </div>
    <div class="field">
      <label for="t-auth">Authorization header (optional)</label>
      {#if authHeaderSet && !clearAuthHeader}
        <p class="current-value">A header is set. <button type="button" class="text-btn" on:click={() => (clearAuthHeader = true)}>Remove</button></p>
      {:else if clearAuthHeader}
        <p class="current-value">The header will be removed. <button type="button" class="text-btn" on:click={() => (clearAuthHeader = false)}>Undo</button></p>
      {/if}
      <input id="t-auth" name="authorizationHeader" type="password" spellcheck="false" autocomplete="new-password"
        placeholder={authHeaderSet ? 'Enter new value to replace…' : 'Bearer …'} bind:value={authHeader} />
    </div>

    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    {#if successNote}<p class="msg success" role="status">{successNote}</p>{/if}

    <SettingsSaveButton {saving} disabled={busy || !endpoint.trim()} label="Verify & Save Tracing Settings" busyLabel="Verifying…" on:click={handleSave} />
  </div>
{/if}
