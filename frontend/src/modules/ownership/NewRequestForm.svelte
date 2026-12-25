<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { ownershipApi } from './ownershipApi.js';
  import ActionDialog from './ActionDialog.svelte';

  const MAX_REASON = 1000;
  const dispatch = createEventDispatcher();

  let myTeams = [];
  let teamOptions = [];
  let clusters = [];
  let topicNames = [];

  let type = 'TAKE';
  let teamId = '';
  let receivingTeamId = '';
  let cluster = '';
  let selected = {};
  let topicFilter = '';
  let ofTeamId = '';
  let reason = '';
  let busy = false;
  let error = null;

  $: chosenTopics = Object.keys(selected).filter((t) => selected[t]);
  $: shownTopics = topicNames.filter((t) => t.toLowerCase().includes(topicFilter.trim().toLowerCase()));
  $: ready = teamId !== '' && reason.trim() !== '' && (chosenTopics.length > 0 || ofTeamId !== '')
    && (type === 'TAKE' || receivingTeamId !== '');

  async function loadTopics() {
    selected = {};
    topicNames = [];
    if (!cluster) return;
    try {
      const res = await fetch(`/api/topics?clusterName=${encodeURIComponent(cluster)}`);
      topicNames = res.ok ? (await res.json()).map((t) => t.name) : [];
    } catch {
      topicNames = [];
    }
  }

  async function submit() {
    busy = true;
    error = null;
    try {
      await ownershipApi.createRequest({
        type,
        teamId: Number(teamId),
        receivingTeamId: type === 'HANDOVER' ? Number(receivingTeamId) : null,
        topics: {
          cluster,
          topics: chosenTopics,
          topicsOfTeamId: chosenTopics.length === 0 && ofTeamId !== '' ? Number(ofTeamId) : null,
        },
        reason: reason.trim(),
      });
      dispatch('created');
    } catch (e) {
      error = e.message;
    } finally {
      busy = false;
    }
  }

  onMount(async () => {
    try {
      [myTeams, teamOptions, clusters] = await Promise.all([
        ownershipApi.myTeams(),
        ownershipApi.teamOptions(),
        fetch('/api/registry/clusters').then((r) => (r.ok ? r.json() : [])),
      ]);
      cluster = clusters[0] ?? '';
      await loadTopics();
    } catch (e) {
      error = e.message;
    }
  });
</script>

<ActionDialog title="New ownership request" confirmLabel="File request" showComment={false} {busy} {error} confirmDisabled={!ready}
              on:cancel={() => dispatch('cancel')} on:confirm={submit}>
  <div class="grid">
  <div class="field wide">
    <label for="req-type">Request</label>
    <select id="req-type" name="type" bind:value={type}>
      <option value="TAKE">Take over topics (my team becomes the owner)</option>
      <option value="HANDOVER">Hand over topics my team owns</option>
    </select>
  </div>
  <div class="field">
    <label for="req-team">{type === 'TAKE' ? 'Requesting team' : 'Handing over team'}</label>
    <select id="req-team" name="teamId" bind:value={teamId}>
      <option value="">Select a team you belong to</option>
      {#each myTeams as t (t.id)}<option value={t.id}>{t.name}</option>{/each}
    </select>
  </div>
  {#if type === 'HANDOVER'}
    <div class="field">
      <label for="req-receiving">Receiving team</label>
      <select id="req-receiving" name="receivingTeamId" bind:value={receivingTeamId}>
        <option value="">Select a team</option>
        {#each teamOptions as t (t.id)}<option value={t.id}>{t.name}</option>{/each}
      </select>
    </div>
  {/if}
  <div class="field">
    <label for="req-cluster">Cluster</label>
    <select id="req-cluster" name="cluster" bind:value={cluster} on:change={loadTopics}>
      {#each clusters as c (c)}<option value={c}>{c}</option>{/each}
    </select>
  </div>
  </div>
  <div class="field">
    <label for="req-all-of">All topics currently owned by a team (instead of picking topics)</label>
    <select id="req-all-of" name="ofTeamId" bind:value={ofTeamId}>
      <option value="">— pick topics below —</option>
      {#each teamOptions as t (t.id)}<option value={t.id}>{t.name}</option>{/each}
    </select>
  </div>
  <div class="field">
    <label for="req-filter">Topics ({chosenTopics.length} selected)</label>
    <input id="req-filter" name="topicFilter" autocomplete="off" placeholder="Filter topics…" bind:value={topicFilter} />
    <div class="topics">
      {#each shownTopics as name (name)}
        <label class="topic"><input type="checkbox" bind:checked={selected[name]} /> <span translate="no">{name}</span></label>
      {:else}
        <span class="muted">No topics to show.</span>
      {/each}
    </div>
  </div>
  <div class="field">
    <label for="req-reason">Reason (required, shared by all topics)</label>
    <textarea id="req-reason" name="reason" rows="3" maxlength={MAX_REASON} bind:value={reason}></textarea>
  </div>
  {#if !ready}<p class="muted hint">Choose a team, topics (or a team’s topics) and give a reason.</p>{/if}
</ActionDialog>

<style>
  .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
  .wide { grid-column: 1 / -1; }
  .topics { max-height: 160px; overflow-y: auto; border: 1px solid var(--color-border); border-radius: var(--radius-sm); padding: 4px 8px; background: var(--color-surface-sunken); }
  .topic { display: flex; align-items: center; gap: 6px; padding: 2px 0; font-size: 12px; font-family: var(--font-mono); color: var(--color-text-primary); }
  .field { display: flex; flex-direction: column; gap: 4px; font-size: 12px; font-weight: 500; color: var(--color-text-secondary); }
  .muted { color: var(--color-text-muted); font-size: 12px; margin: 0; }
  .hint { padding: 8px 12px; border-radius: var(--radius-sm); background: var(--color-surface-hover); }
  @media (max-width: 520px) { .grid { grid-template-columns: 1fr; } }
</style>
