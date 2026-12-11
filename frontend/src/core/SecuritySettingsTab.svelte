<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { loadSettings, saveSettings } from './settingsApi.js';
  import StateBlock from './StateBlock.svelte';
  import SettingsSaveButton from './SettingsSaveButton.svelte';

  export let busy = false;
  const dispatch = createEventDispatcher();

  const URL = '/api/admin/settings/security';
  const ROLES = ['ADMIN', 'USER'];

  let mode = 'jaas';
  let topicContentRoles = ['ADMIN'];
  let apiClients = [];
  let ldap = {};
  let oidc = {};
  let roleMappingsText = '';
  let ldapPassword = '';
  let clearLdapPassword = false;
  let oidcSecret = '';
  let clearOidcSecret = false;

  let loading = true;
  let saving = false;
  let error = null;
  let successNote = null;

  const toMappingsText = (m) => Object.entries(m || {}).map(([role, group]) => `${role}=${group}`).join('\n');
  const toMappings = (text) => Object.fromEntries(
    text.split('\n').map((l) => l.trim()).filter((l) => l.includes('='))
      .map((l) => [l.slice(0, l.indexOf('=')).trim(), l.slice(l.indexOf('=') + 1).trim()]));

  onMount(async () => {
    try {
      const data = await loadSettings(URL);
      mode = data.mode;
      topicContentRoles = data.topicContentRoles;
      apiClients = data.apiClients.map((c) => ({ name: c.name, tokenSet: c.tokenSet, token: '' }));
      ldap = data.ldap;
      oidc = data.oidc;
      roleMappingsText = toMappingsText(data.ldap.roleMappings);
    } catch (e) {
      error = e.message;
    } finally {
      loading = false;
    }
  });

  function toggleRole(role) {
    topicContentRoles = topicContentRoles.includes(role)
      ? topicContentRoles.filter((r) => r !== role)
      : [...topicContentRoles, role];
  }

  const addClient = () => (apiClients = [...apiClients, { name: '', tokenSet: false, token: '' }]);
  function removeClient(i) {
    const { name } = apiClients[i];
    if (name && !confirm(`Remove API client '${name}'? This happens when you save.`)) return;
    apiClients = apiClients.filter((_, idx) => idx !== i);
  }

  async function handleSave() {
    saving = true;
    error = null;
    successNote = null;
    try {
      const data = await saveSettings(URL, {
        mode,
        topicContentRoles,
        apiClients: apiClients.map((c) => ({ name: c.name, token: c.token.trim() })),
        ldap: { ...ldap, password: ldapPassword.trim(), clearPassword: clearLdapPassword,
                roleMappings: toMappings(roleMappingsText) },
        oidc: { ...oidc, clientSecret: oidcSecret.trim(), clearClientSecret: clearOidcSecret },
      });
      successNote = data.note;
      ldap.passwordSet = clearLdapPassword ? false : ldap.passwordSet || !!ldapPassword.trim();
      oidc.clientSecretSet = clearOidcSecret ? false : oidc.clientSecretSet || !!oidcSecret.trim();
      apiClients = apiClients.map((c) => ({ ...c, tokenSet: c.tokenSet || !!c.token.trim(), token: '' }));
      ldapPassword = ''; oidcSecret = ''; clearLdapPassword = false; clearOidcSecret = false;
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
    <p class="section-hint">How people and tools sign in. Saving verifies the selected mode (an LDAP bind or an OIDC endpoint call), then restarts the application. The JAAS users in application.yml always stay available as the fallback.</p>

    <div class="field">
      <label for="s-mode">Sign-in mode</label>
      <select id="s-mode" name="signInMode" bind:value={mode}>
        <option value="jaas">JAAS (users in application.yml)</option>
        <option value="ldap">LDAP</option>
        <option value="oidc">OIDC</option>
      </select>
    </div>

    <div class="field" role="group" aria-labelledby="s-roles">
      <span id="s-roles" class="field-label">Roles allowed to read topic content</span>
      {#each ROLES as role}
        <label class="enable-row">
          <input type="checkbox" name="topicContentRole" checked={topicContentRoles.includes(role)} on:change={() => toggleRole(role)} />
          {role}
        </label>
      {/each}
    </div>

    <fieldset class="cluster">
      <legend>API clients</legend>
      {#each apiClients as client, i}
        <div class="field">
          <input type="text" name="apiClientName" aria-label="API client name" placeholder="ci-pipeline…" autocomplete="off" spellcheck="false" bind:value={client.name} />
          <input type="password" name="apiClientToken" aria-label="API client token" autocomplete="new-password" spellcheck="false"
            placeholder={client.tokenSet ? 'Token set — enter a new one to replace…' : 'Token (16+ characters)…'}
            bind:value={client.token} />
          <button type="button" class="text-btn danger" on:click={() => removeClient(i)}>Remove Client</button>
        </div>
      {/each}
      <button type="button" class="btn-secondary" on:click={addClient}>Add API Client</button>
    </fieldset>

    {#if mode === 'ldap'}
      <fieldset class="cluster">
        <legend>LDAP</legend>
        <div class="field"><label for="l-url">URL</label><input id="l-url" name="ldapUrl" type="url" autocomplete="off" spellcheck="false" bind:value={ldap.url} /></div>
        <div class="field"><label for="l-base">Base</label><input id="l-base" name="ldapBase" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.base} /></div>
        <div class="field"><label for="l-dn">Bind DN</label><input id="l-dn" name="ldapBindDn" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.userDn} /></div>
        <div class="field">
          <label for="l-pass">Bind password</label>
          {#if ldap.passwordSet && !clearLdapPassword}
            <p class="current-value">A password is set. <button type="button" class="text-btn" on:click={() => (clearLdapPassword = true)}>Remove</button></p>
          {:else if clearLdapPassword}
            <p class="current-value">The password will be removed. <button type="button" class="text-btn" on:click={() => (clearLdapPassword = false)}>Undo</button></p>
          {/if}
          <input id="l-pass" name="ldapBindPassword" type="password" autocomplete="new-password"
            placeholder={ldap.passwordSet ? 'Enter new password to replace…' : 'Password…'} bind:value={ldapPassword} />
        </div>
        <div class="field"><label for="l-usb">User search base</label><input id="l-usb" name="ldapUserSearchBase" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.userSearchBase} /></div>
        <div class="field"><label for="l-usf">User search filter</label><input id="l-usf" name="ldapUserSearchFilter" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.userSearchFilter} /></div>
        <div class="field"><label for="l-gsb">Group search base (optional)</label><input id="l-gsb" name="ldapGroupSearchBase" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.groupSearchBase} /></div>
        <div class="field"><label for="l-gsf">Group search filter (optional)</label><input id="l-gsf" name="ldapGroupSearchFilter" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.groupSearchFilter} /></div>
        <div class="field"><label for="l-ura">User role attribute</label><input id="l-ura" name="ldapUserRoleAttribute" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.userRoleAttribute} /></div>
        <div class="field"><label for="l-dr">Default role</label><input id="l-dr" name="ldapDefaultRole" type="text" autocomplete="off" spellcheck="false" bind:value={ldap.defaultRole} /></div>
        <div class="field">
          <label for="l-rm">Role mappings (ROLE=group, one per line)</label>
          <textarea id="l-rm" name="ldapRoleMappings" rows="3" autocomplete="off" spellcheck="false" bind:value={roleMappingsText}></textarea>
        </div>
        <label class="enable-row"><input type="checkbox" name="ldapSslNoVerify" bind:checked={ldap.sslNoVerify} /> Do not verify the TLS certificate</label>
      </fieldset>
    {/if}

    {#if mode === 'oidc'}
      <fieldset class="cluster">
        <legend>OIDC</legend>
        <div class="field"><label for="o-iss">Issuer URI</label><input id="o-iss" name="oidcIssuerUri" type="url" autocomplete="off" spellcheck="false" bind:value={oidc.issuerUri} /></div>
        <div class="field"><label for="o-cid">Client id</label><input id="o-cid" name="oidcClientId" type="text" autocomplete="off" spellcheck="false" bind:value={oidc.clientId} /></div>
        <div class="field">
          <label for="o-sec">Client secret</label>
          {#if oidc.clientSecretSet && !clearOidcSecret}
            <p class="current-value">A secret is set. <button type="button" class="text-btn" on:click={() => (clearOidcSecret = true)}>Remove</button></p>
          {:else if clearOidcSecret}
            <p class="current-value">The secret will be removed. <button type="button" class="text-btn" on:click={() => (clearOidcSecret = false)}>Undo</button></p>
          {/if}
          <input id="o-sec" name="oidcClientSecret" type="password" autocomplete="new-password"
            placeholder={oidc.clientSecretSet ? 'Enter new secret to replace…' : 'Secret…'} bind:value={oidcSecret} />
        </div>
        <div class="field"><label for="o-ac">Admin claim</label><input id="o-ac" name="oidcAdminClaim" type="text" autocomplete="off" spellcheck="false" bind:value={oidc.adminClaim} /></div>
        <div class="field"><label for="o-ag">Admin group value</label><input id="o-ag" name="oidcAdminGroupValue" type="text" autocomplete="off" spellcheck="false" bind:value={oidc.adminGroupValue} /></div>
        <div class="field"><label for="o-ug">User group value</label><input id="o-ug" name="oidcUserGroupValue" type="text" autocomplete="off" spellcheck="false" bind:value={oidc.userGroupValue} /></div>
      </fieldset>
    {/if}

    {#if error}<p class="msg error" role="alert">{error}</p>{/if}
    {#if successNote}<p class="msg success" role="status">{successNote}</p>{/if}

    <SettingsSaveButton {saving} disabled={busy} label="Verify & Save Security Settings" busyLabel="Verifying…" on:click={handleSave} />
  </div>
{/if}
