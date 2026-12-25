<script>
  import { createEventDispatcher, onMount } from 'svelte';
  import { authUser } from '../../core/auth.js';
  import StateBlock from '../../core/StateBlock.svelte';
  import { ownershipApi } from './ownershipApi.js';
  import { ageLabel, bulkSummary, positionLabel } from './ownershipFormat.js';
  import ActionDialog from './ActionDialog.svelte';
  import NewRequestForm from './NewRequestForm.svelte';

  export let isAdmin = false;
  export let creating = false;
  const dispatch = createEventDispatcher();

  let requests = [];
  let myTeamIds = [];
  let waitingForMe = false;
  let oldestFirst = true;
  let loading = true;
  let error = null;
  let notice = null;
  let pendingAction = null; // { kind, request, batch, competitors }
  let dialogError = null;
  let busy = false;

  $: me = $authUser?.username;
  $: shown = oldestFirst ? requests : [...requests].reverse();

  async function load() {
    loading = true;
    error = null;
    try {
      [requests, myTeamIds] = await Promise.all([
        ownershipApi.pending(waitingForMe),
        ownershipApi.myTeams().then((teams) => teams.map((t) => t.id)),
      ]);
    } catch (e) {
      error = e.message;
    } finally {
      loading = false;
    }
  }

  const isCounterpartyMember = (r) => r.counterparty && myTeamIds.includes(r.counterparty.id);
  const canWithdraw = (r) => isAdmin || r.requesterId === me;

  async function start(kind, request, batch = false) {
    dialogError = null;
    const competitors = kind === 'approve' && isAdmin ? await ownershipApi.competitors(request.id).catch(() => []) : [];
    pendingAction = { kind, request, batch, competitors };
  }

  const ACTIONS = {
    approve: (a, c) => (a.batch ? ownershipApi.approveBatch(a.request.batchId, c) : ownershipApi.approve(a.request.id, c)),
    reject: (a, c) => (a.batch ? ownershipApi.rejectBatch(a.request.batchId, c) : ownershipApi.reject(a.request.id, c)),
    'team-approve': (a, c) => (a.batch ? ownershipApi.decideBatch(a.request.batchId, 'APPROVE', c) : ownershipApi.decide(a.request.id, 'APPROVE', c)),
    'team-reject': (a, c) => (a.batch ? ownershipApi.decideBatch(a.request.batchId, 'REJECT', c) : ownershipApi.decide(a.request.id, 'REJECT', c)),
    withdraw: (a, c) => ownershipApi.withdraw(a.request.id, c),
  };
  const TITLES = {
    approve: 'Approve request', reject: 'Reject request', 'team-approve': 'Approve for your team',
    'team-reject': 'Reject for your team', withdraw: 'Withdraw request',
  };

  async function confirm(event) {
    busy = true;
    dialogError = null;
    try {
      const result = await ACTIONS[pendingAction.kind](pendingAction, event.detail);
      notice = Array.isArray(result) ? bulkSummary(result)
        : result?.supersededRequestIds?.length ? `Approved. ${result.supersededRequestIds.length} competing request(s) closed.` : 'Done.';
      pendingAction = null;
      await load();
      dispatch('changed');
    } catch (e) {
      dialogError = e.message;
    } finally {
      busy = false;
    }
  }

  async function created() {
    creating = false;
    notice = 'Request filed.';
    await load();
    dispatch('changed');
  }

  onMount(load);
</script>

<div class="toolbar own-spread">
  <label class="enable-row"><input type="checkbox" name="waitingForMe" bind:checked={waitingForMe} on:change={load} /> Waiting for me</label>
  <div class="toolbar">
    <button type="button" class="btn btn-xs" on:click={() => (oldestFirst = !oldestFirst)}>Age: {oldestFirst ? 'oldest first' : 'newest first'}</button>
    <button type="button" class="btn btn-xs" on:click={load}>Refresh</button>
  </div>
</div>

{#if error}<p class="msg error" role="alert">{error}</p>{/if}
{#if notice}<p class="msg success" role="status">{notice}</p>{/if}

{#if loading}
  <StateBlock kind="loading" message="Loading requests…" inline />
{:else if requests.length === 0}
  <div class="own-empty">
    <StateBlock kind="empty" title="No pending requests"
                message="Requests to take or hand over topics wait here until an admin decides. Use “New request” to file one." inline />
  </div>
{:else}
  <div class="own-table-wrap"><table>
    <thead>
      <tr><th>Topic</th><th>Request</th><th>Requester</th><th>Reason</th><th>Counterparty</th><th>Age</th><th>Actions</th></tr>
    </thead>
    <tbody>
      {#each shown as r (r.id)}
        <tr class:own-aged={r.aged}>
          <td>
            <span class="own-topic" translate="no">{r.cluster} / {r.topic}</span>
            {#if r.topicExists === false}<span class="tag warn">topic no longer exists</span>{/if}
            {#if r.competing}<span class="tag warn">conflict</span>{/if}
            {#if r.batchId}<span class="tag">batch</span>{/if}
          </td>
          <td>
            <span class="own-badge pending">{r.type === 'TAKE' ? 'Take' : 'Handover'}</span> <span class="own-chip team">{r.initiator.name}</span>
            {#if r.initiatorMembers.length}<div class="muted">{r.initiatorMembers.join(', ')}</div>{/if}
          </td>
          <td>{r.requesterName}</td>
          <td>{r.reason}</td>
          <td>
            {#if r.counterparty}
              <span class="own-chip team">{r.counterparty.name}</span>
              {#if r.counterpartyMembers.length}<div class="muted">{r.counterpartyMembers.join(', ')}</div>{/if}
              <div class="muted">{positionLabel(r.counterpartyPosition)}</div>
              {#if r.counterpartyPosition?.comment}<div class="muted">“{r.counterpartyPosition.comment}”</div>{/if}
            {:else}<span class="muted">none — straight to admins</span>{/if}
          </td>
          <td><span class="own-badge" class:aged={r.aged} class:pending={!r.aged} title={r.aged ? 'Waiting for a long time' : ''}>{ageLabel(r.ageDays)}</span></td>
          <td>
            <div class="row-actions">
              {#if isCounterpartyMember(r)}
                <button type="button" class="btn btn-xs" on:click={() => start('team-approve', r)}>Approve for team</button>
                <button type="button" class="btn btn-xs" on:click={() => start('team-reject', r)}>Reject for team</button>
                {#if r.batchId}<button type="button" class="btn btn-xs btn-ghost" on:click={() => start('team-approve', r, true)}>Approve batch</button>{/if}
              {/if}
              {#if isAdmin}
                <button type="button" class="btn btn-xs btn-primary" disabled={r.topicExists === false || r.counterpartyPosition?.decision === 'REJECT'}
                        on:click={() => start('approve', r)}>Approve</button>
                <button type="button" class="btn btn-xs" on:click={() => start('reject', r)}>Reject</button>
                {#if r.batchId}
                  <button type="button" class="btn btn-xs btn-ghost" on:click={() => start('approve', r, true)}>Approve all</button>
                  <button type="button" class="btn btn-xs btn-ghost" on:click={() => start('reject', r, true)}>Reject all</button>
                {/if}
              {/if}
              {#if canWithdraw(r)}<button type="button" class="btn btn-xs btn-ghost" on:click={() => start('withdraw', r)}>Withdraw</button>{/if}
            </div>
          </td>
        </tr>
      {/each}
    </tbody>
  </table></div>
{/if}

{#if creating}
  <NewRequestForm on:created={created} on:cancel={() => (creating = false)} />
{/if}

{#if pendingAction}
  <ActionDialog
    title={TITLES[pendingAction.kind] + (pendingAction.batch ? ' (whole batch)' : '')}
    commentRequired={pendingAction.kind === 'reject' || pendingAction.kind === 'team-reject'}
    confirmLabel="Confirm" {busy} error={dialogError}
    on:cancel={() => (pendingAction = null)} on:confirm={confirm}
  >
    <p><span translate="no">{pendingAction.request.cluster} / {pendingAction.request.topic}</span></p>
    {#if pendingAction.kind === 'approve' && pendingAction.competitors.length > 0}
      <p class="msg error">Approving closes these competing requests (archived as superseded):</p>
      <ul>
        {#each pendingAction.competitors as c (c.id)}
          <li>{c.initiator.name} — {c.requesterName}, {ageLabel(c.ageDays)}: “{c.reason}” ({positionLabel(c.counterpartyPosition)})</li>
        {/each}
      </ul>
    {/if}
  </ActionDialog>
{/if}
