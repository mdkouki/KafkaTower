<script>
  import { onMount } from 'svelte';
  import StateBlock from '../../core/StateBlock.svelte';
  import { ownershipApi } from './ownershipApi.js';
  import { bulkSummary } from './ownershipFormat.js';
  import ActionDialog from './ActionDialog.svelte';

  const EVENT_LABEL = {
    CREATED: 'created', CHANGED: 'changed', ADMIN_ASSIGNED: 'assigned by admin',
    ADMIN_REASSIGNED: 'reassigned by admin', ADMIN_CLEARED: 'cleared by admin', PURGED: 'purged (topic gone)',
  };

  let clusters = [];
  let teams = [];
  let cluster = '';
  let owners = [];
  let selected = {};
  let historyTopic = null;
  let events = [];
  let assignTo = '';
  let manualTopic = '';
  let action = null; // 'assign' | 'clear' | 'purge'
  let purgeTarget = null;
  let busy = false;
  let error = null;
  let notice = null;

  $: chosen = Object.keys(selected).filter((t) => selected[t]);

  async function loadOwners() {
    error = null;
    selected = {};
    owners = cluster ? await ownershipApi.adminOwners(cluster).catch((e) => { error = e.message; return []; }) : [];
  }

  async function showHistory(topic) {
    historyTopic = topic;
    events = await ownershipApi.history(cluster, topic).catch((e) => { error = e.message; return []; });
  }

  async function confirm(event) {
    busy = true;
    error = null;
    try {
      const comment = event.detail;
      if (action === 'assign') notice = bulkSummary(await ownershipApi.assign(cluster, topicsToChange(), Number(assignTo), comment));
      else if (action === 'clear') notice = bulkSummary(await ownershipApi.clear(cluster, chosen, comment));
      else {
        await ownershipApi.purge(cluster, purgeTarget, comment);
        notice = `Ownership of ${purgeTarget} purged.`;
      }
      action = null;
      await loadOwners();
      if (historyTopic) await showHistory(historyTopic);
    } catch (e) {
      error = e.message;
    } finally {
      busy = false;
    }
  }

  const topicsToChange = () => [...chosen, ...(manualTopic.trim() ? [manualTopic.trim()] : [])];

  onMount(async () => {
    [clusters, teams] = await Promise.all([
      fetch('/api/registry/clusters').then((r) => (r.ok ? r.json() : [])).catch(() => []),
      ownershipApi.teamOptions().catch(() => []),
    ]);
    cluster = clusters[0] ?? '';
    await loadOwners();
  });
</script>

<div class="toolbar">
  <label for="hist-cluster">Cluster</label>
  <select id="hist-cluster" name="cluster" bind:value={cluster} on:change={loadOwners}>
    {#each clusters as c (c)}<option value={c}>{c}</option>{/each}
  </select>
</div>

{#if error}<p class="msg error" role="alert">{error}</p>{/if}
{#if notice}<p class="msg success" role="status">{notice}</p>{/if}

<section class="card" aria-label="Owners">
  <h4>Owners in {cluster}</h4>
  {#if owners.length === 0}
    <div class="own-empty">
      <StateBlock kind="empty" title="No owned topics in this cluster" message="Assign a team below to give a topic its first owner." inline />
    </div>
  {:else}
    <div class="own-table-wrap"><table>
      <thead><tr><th></th><th>Topic</th><th>Owner</th><th>Since</th><th></th></tr></thead>
      <tbody>
        {#each owners as o (o.owner.topic)}
          <tr>
            <td><input type="checkbox" aria-label="Select {o.owner.topic}" bind:checked={selected[o.owner.topic]} /></td>
            <td class="own-topic" translate="no">{o.owner.topic} {#if !o.topicExists}<span class="tag warn">topic no longer exists</span>{/if}</td>
            <td><span class="own-chip team">{o.owner.teamName}</span></td>
            <td>{new Date(o.owner.assignedAt).toLocaleString()}</td>
            <td class="row-actions">
              <button type="button" class="btn btn-xs" on:click={() => showHistory(o.owner.topic)}>History</button>
              {#if !o.topicExists}<button type="button" class="btn btn-xs btn-outline" on:click={() => { purgeTarget = o.owner.topic; action = 'purge'; }}>Purge</button>{/if}
            </td>
          </tr>
        {/each}
      </tbody>
    </table></div>
  {/if}
  <div class="toolbar own-assign">
    <label for="hist-team">Assign / reassign to</label>
    <select id="hist-team" name="assignTo" bind:value={assignTo}><option value="">Select a team</option>{#each teams as t (t.id)}<option value={t.id}>{t.name}</option>{/each}</select>
    <input aria-label="Another topic to assign" name="manualTopic" autocomplete="off" placeholder="Another topic name (optional)" bind:value={manualTopic} />
    <button type="button" class="btn btn-sm" disabled={!assignTo || (chosen.length === 0 && !manualTopic.trim())} on:click={() => (action = 'assign')}>Assign</button>
    <button type="button" class="btn btn-sm btn-outline" disabled={chosen.length === 0} on:click={() => (action = 'clear')}>Clear owner</button>
  </div>
</section>

{#if historyTopic}
  <section class="card" aria-label="History of {historyTopic}">
    <h4>History of <span translate="no">{historyTopic}</span></h4>
    <div class="own-table-wrap"><table>
      <thead><tr><th>When</th><th>Event</th><th>Team</th><th>Requested by</th><th>Decided by</th><th>Comment</th><th>Request</th></tr></thead>
      <tbody>
        {#each events as e (e.id)}
          <tr>
            <td>{new Date(e.decidedAt).toLocaleString()}</td>
            <td><span class="own-badge">{EVENT_LABEL[e.type]}</span></td>
            <td>{e.previousTeamName ?? '—'} → <span class="own-chip team">{e.teamName ?? '—'}</span></td>
            <td>{e.requesterName ? `${e.requesterName}, ${new Date(e.requestedAt).toLocaleString()}` : '—'}</td>
            <td>{e.approverName}</td>
            <td>{e.comment ?? ''}</td>
            <td>{e.requestId ? `#${e.requestId}` : '—'}</td>
          </tr>
        {/each}
      </tbody>
    </table></div>
    {#if events.length === 0}<p class="own-hint">No events recorded for this topic.</p>{/if}
  </section>
{/if}

{#if action}
  <ActionDialog
    title={action === 'assign' ? 'Assign topics' : action === 'clear' ? 'Clear owners' : 'Purge ownership'}
    confirmLabel="Confirm" {busy} {error}
    on:cancel={() => (action = null)} on:confirm={confirm}
  >
    <p translate="no">{action === 'purge' ? purgeTarget : (action === 'assign' ? topicsToChange() : chosen).join(', ')}</p>
  </ActionDialog>
{/if}
