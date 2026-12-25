<script>
  import { onMount } from 'svelte';
  import StateBlock from '../../core/StateBlock.svelte';
  import { ownershipApi } from './ownershipApi.js';

  export let isAdmin = false;

  const SOURCE_LABEL = { DIRECT: 'direct', GROUP: 'group', BOTH: 'direct + group' };

  let teams = [];
  let loading = true;
  let error = null;
  let notice = null;

  let newName = '';
  let renaming = {};
  let groupText = {};
  let memberQuery = {};
  let memberHits = {};

  async function load() {
    loading = true;
    error = null;
    try {
      teams = await (isAdmin ? ownershipApi.adminTeams() : ownershipApi.myTeams());
      groupText = Object.fromEntries(teams.map((t) => [t.id, t.groups.join('\n')]));
    } catch (e) {
      error = e.message;
    } finally {
      loading = false;
    }
  }

  async function run(action, success) {
    error = null;
    notice = null;
    try {
      await action();
      notice = success;
      await load();
    } catch (e) {
      error = e.message;
    }
  }

  const createTeam = () => run(async () => { await ownershipApi.createTeam(newName.trim()); newName = ''; }, 'Team created.');
  const rename = (team) => run(async () => { await ownershipApi.renameTeam(team.id, renaming[team.id]); delete renaming[team.id]; }, 'Team renamed.');
  const removeTeam = (team) => run(() => ownershipApi.deleteTeam(team.id), `Team ${team.name} deleted.`);
  const saveGroups = (team) => run(() => ownershipApi.linkGroups(team.id, groupText[team.id].split('\n')), 'Groups saved. Membership follows at each member’s next login.');
  const removeMember = (team, member) => run(() => ownershipApi.removeMember(team.id, member.userId), 'Member removed.');
  const addMember = (team, hit) => run(async () => {
    await ownershipApi.addMember(team.id, hit.id);
    memberHits[team.id] = [];
    memberQuery[team.id] = '';
  }, 'Member added.');

  async function searchUsers(team) {
    const query = (memberQuery[team.id] ?? '').trim();
    memberHits[team.id] = query ? await ownershipApi.findUsers(query).catch(() => []) : [];
    memberHits = memberHits;
  }

  onMount(load);
</script>

{#if loading}
  <StateBlock kind="loading" message="Loading teams…" inline />
{:else}
  {#if error}<p class="msg error" role="alert">{error}</p>{/if}
  {#if notice}<p class="msg success" role="status">{notice}</p>{/if}

  {#if isAdmin}
    <div class="toolbar">
      <label for="new-team">New team</label>
      <input id="new-team" name="newTeam" autocomplete="off" bind:value={newName} placeholder="Team name" />
      <button type="button" class="btn btn-sm btn-primary" disabled={!newName.trim()} on:click={createTeam}>Create</button>
    </div>
  {:else}
    <p class="own-hint">The teams you belong to.</p>
  {/if}

  {#if teams.length === 0}
    <div class="own-empty">
      <StateBlock kind="empty" title={isAdmin ? 'No teams yet' : 'You are not in any team'}
                  message={isAdmin ? 'Create a team above, then add the users who have signed in.' : 'Ask an admin to add you to a team, or to link a group to it.'} inline />
    </div>
  {/if}

  {#each teams as team (team.id)}
    <section class="card" aria-label="Team {team.name}">
      <header class="toolbar own-team-head">
        <h3 class="own-team-name">{team.name}</h3>
        <span class="own-chip">{team.members.length} {team.members.length === 1 ? 'member' : 'members'}</span>
        {#if team.noMembers}<span class="tag warn">no members</span>{/if}
        {#if isAdmin}
          <input aria-label="Rename {team.name}" name="rename-{team.id}" autocomplete="off" placeholder="New name"
                 bind:value={renaming[team.id]} />
          <button type="button" class="btn btn-xs" disabled={!renaming[team.id]?.trim()} on:click={() => rename(team)}>Rename</button>
          <button type="button" class="btn btn-xs btn-outline btn-error" on:click={() => removeTeam(team)}>Delete</button>
        {/if}
      </header>

      <div class="own-table-wrap"><table>
        <thead><tr><th>Member</th><th>Source</th>{#if isAdmin}<th></th>{/if}</tr></thead>
        <tbody>
          {#each team.members as member (member.userId)}
            <tr>
              <td title={member.userId}>{member.displayName}</td>
              <td><span class="own-chip">{SOURCE_LABEL[member.source]}</span></td>
              {#if isAdmin}
                <td>{#if member.source !== 'GROUP'}<button type="button" class="btn btn-xs btn-ghost" on:click={() => removeMember(team, member)}>Remove</button>{/if}</td>
              {/if}
            </tr>
          {/each}
        </tbody>
      </table></div>

      {#if isAdmin}
        <div class="toolbar">
          <input aria-label="Find a user to add to {team.name}" name="member-{team.id}" autocomplete="off"
                 placeholder="Find a known user by name or id" bind:value={memberQuery[team.id]} on:input={() => searchUsers(team)} />
          {#each memberHits[team.id] ?? [] as hit (hit.id)}
            <button type="button" class="btn btn-xs" title={hit.id} on:click={() => addMember(team, hit)}>+ {hit.displayName}</button>
          {/each}
        </div>
        <div class="field">
          <label for="groups-{team.id}">Linked LDAP groups / OIDC group values (one per line)</label>
          <textarea id="groups-{team.id}" name="groups-{team.id}" rows="2" bind:value={groupText[team.id]}></textarea>
          <button type="button" class="btn btn-xs" on:click={() => saveGroups(team)}>Save groups</button>
        </div>
      {:else if team.groups.length > 0}
        <p class="own-hint">Linked groups: {#each team.groups as group (group)}<span class="own-chip">{group}</span>{/each}</p>
      {/if}
    </section>
  {/each}
{/if}

<style>
  .own-team-head { gap: 10px; }
  .own-team-name { margin: 0; font-size: 15px; font-weight: 600; color: var(--color-text-primary); margin-right: auto; }
</style>
