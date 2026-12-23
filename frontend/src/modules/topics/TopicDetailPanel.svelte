<script>
  import { fly } from 'svelte/transition';
  import { motionParams } from '../../core/motion.js';
  import { formatNumber } from '../../core/format.js';
  import StateBlock from '../../core/StateBlock.svelte';
  import ConsoleIdentity from '../ConsoleIdentity.svelte';
  import PillTabStack from '../PillTabStack.svelte';
  import LagBar from '../LagBar.svelte';
  import { lagSeverity, maxLag, LAG_SEVERITY } from '../lag.js';
  import HudPanel from '../registry/HudPanel.svelte';

  export let detail; // { name, partitionCount, replicationFactor, internal, configs, producers, consumers }
  export let clusterName;
  export let ownerName = null; // owning team, or "—" when none; null while topic ownership is off

  const DEFAULT_TAB = 'properties';
  const GROUPS_TAB = 'groups';

  let activeTab = DEFAULT_TAB;
  // A fresh topic always opens on the first card rather than remembering
  // whatever was on top for the previously selected topic.
  $: if (detail && detail.name) activeTab = DEFAULT_TAB;

  $: categories = detail ? [
    { id: DEFAULT_TAB, label: 'Properties', color: 'var(--color-success)' },
    { id: 'producers', label: 'Producers', color: 'var(--color-warning)', count: detail.producers.length },
    { id: 'consumers', label: 'Consumers', color: 'var(--color-accent)', count: detail.consumers.length },
    { id: GROUPS_TAB, label: 'Groups & Lag', color: 'var(--color-info)' },
  ] : [];

  $: configEntries = detail ? Object.entries(detail.configs || {}) : [];

  // Live consumer-group lag, fetched on demand per topic and cached across tab switches.
  let groupsCache = {}; // topicName -> { loading, error, data }
  $: groupsState = detail ? groupsCache[detail.name] : null;
  $: maxGroupLag = groupsState?.data ? maxLag(groupsState.data.map((g) => g.lag)) : 0;

  function loadGroups() {
    const key = detail.name;
    groupsCache = { ...groupsCache, [key]: { loading: true, error: null, data: null } };
    fetch(`/api/topics/detail/groups?clusterName=${encodeURIComponent(clusterName)}&topic=${encodeURIComponent(key)}`)
      .then(res => {
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        return res.json();
      })
      .then(data => {
        groupsCache = { ...groupsCache, [key]: { loading: false, error: null, data } };
      })
      .catch(e => {
        groupsCache = { ...groupsCache, [key]: { loading: false, error: e.message, data: null } };
      });
  }

  function selectTab(id) {
    activeTab = id;
    if (id === GROUPS_TAB && !groupsCache[detail.name]) loadGroups();
  }
</script>

{#if detail}
  {#key detail.name}
    <div class="console" in:fly={motionParams({ y: 8, duration: 200 })}>
      <ConsoleIdentity text={detail.name}>
        <svg slot="icon" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
          <path d="M4 4h16v4H4z"/><path d="M4 12h10"/><path d="M4 18h16"/>
        </svg>
        <span translate="no">{clusterName}</span> · {formatNumber(detail.partitionCount)}&nbsp;partitions
      </ConsoleIdentity>

      <PillTabStack tabs={categories} active={activeTab} label="Topic category" on:change={(e) => selectTab(e.detail)} let:tab>
        {#if tab.id === DEFAULT_TAB}
          <section class="panel props-panel">
            <header class="panel-head">
              <span class="panel-indicator" style="--panel-color: {tab.color}" aria-hidden="true"></span>
              <h2 class="panel-title">{tab.label}</h2>
            </header>
            <div class="props-body contain-scroll">
              <dl class="props-grid">
                <dt>Partitions</dt><dd>{formatNumber(detail.partitionCount)}</dd>
                <dt>Replication factor</dt><dd>{formatNumber(detail.replicationFactor)}</dd>
                <dt>Internal</dt><dd>{detail.internal ? 'Yes' : 'No'}</dd>
                {#if ownerName !== null}<dt>Owner</dt><dd>{ownerName}</dd>{/if}
              </dl>
              {#if configEntries.length > 0}
                <h3 class="config-title">Configs (Non-Default)</h3>
                <div class="table-wrap">
                  <table>
                    <thead><tr><th>Key</th><th>Value</th></tr></thead>
                    <tbody>
                      {#each configEntries as [k, v]}
                        <tr><td><code translate="no">{k}</code></td><td>{v}</td></tr>
                      {/each}
                    </tbody>
                  </table>
                </div>
              {:else}
                <p class="panel-empty">No non-default configs</p>
              {/if}
            </div>
          </section>
        {:else if tab.id === 'producers'}
          <HudPanel title={tab.label} items={detail.producers} color={tab.color} />
        {:else if tab.id === 'consumers'}
          <HudPanel title={tab.label} items={detail.consumers} color={tab.color} />
        {:else if tab.id === GROUPS_TAB}
          <section class="panel props-panel">
            <header class="panel-head">
              <span class="panel-indicator" style="--panel-color: {tab.color}" aria-hidden="true"></span>
              <h2 class="panel-title">Groups &amp; Lag</h2>
            </header>
            <div class="props-body contain-scroll">
              {#if !groupsState || groupsState.loading}
                <StateBlock kind="loading" inline title="Fetching live consumer-group state…" />
              {:else if groupsState.error}
                <StateBlock kind="error" inline title="Could not reach Kafka" message={groupsState.error} onRetry={loadGroups} />
              {:else if groupsState.data.length === 0}
                <p class="panel-empty">No consumer group is currently subscribed to this topic</p>
              {:else}
                <div class="table-wrap">
                  <table>
                    <thead><tr><th>Group</th><th>State</th><th class="num">Lag</th></tr></thead>
                    <tbody>
                      {#each groupsState.data as g}
                        {@const severity = lagSeverity(g.lag)}
                        <tr class:high-lag={severity === LAG_SEVERITY.HIGH}>
                          <td><code translate="no">{g.groupId}</code></td>
                          <td>{g.state}</td>
                          <td class="num">
                            <LagBar value={g.lag} max={maxGroupLag} {severity}>{formatNumber(g.lag)}</LagBar>
                          </td>
                        </tr>
                      {/each}
                    </tbody>
                  </table>
                </div>
              {/if}
            </div>
          </section>
        {/if}
      </PillTabStack>
    </div>
  {/key}
{/if}

<style>
  .console {
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-lg);
    width: 100%;
    padding: 18px;
    display: flex;
    flex-direction: column;
    gap: 16px;
  }

  /* Properties / Groups panels — same shell as HudPanel but with table/definition-list content. */
  .props-panel {
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    display: flex;
    flex-direction: column;
    height: 100%;
    overflow: hidden;
  }

  .panel-head {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 10px 14px;
    border-bottom: 1px solid var(--color-border);
    flex-shrink: 0;
  }

  .panel-indicator {
    width: 7px;
    height: 7px;
    border-radius: 50%;
    background: var(--panel-color);
    flex-shrink: 0;
  }

  .panel-title {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--color-text-primary);
    flex: 1;
    min-width: 0;
  }

  .panel-empty {
    padding: 16px 14px;
    font-size: 12.5px;
    color: var(--color-text-muted);
  }

  .props-body {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    padding: 14px;
  }

  .props-grid {
    display: grid;
    grid-template-columns: auto 1fr;
    gap: 6px 16px;
    margin-bottom: 18px;
  }
  .props-grid dt {
    font-size: 12px;
    color: var(--color-text-muted);
  }
  .props-grid dd {
    font-family: var(--font-mono);
    font-size: 12.5px;
    color: var(--color-text-primary);
    margin: 0;
    overflow-wrap: anywhere;
  }

  .config-title {
    font-size: 12px;
    font-weight: 600;
    color: var(--color-text-muted);
    margin-bottom: 8px;
  }

  .table-wrap {
    overflow-x: auto;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-sm);
  }

  table {
    width: 100%;
    border-collapse: collapse;
    font-size: 12px;
  }

  th {
    text-align: left;
    padding: 8px 10px;
    font-size: 12px;
    font-weight: 600;
    color: var(--color-text-muted);
    background: var(--color-surface-sunken);
    border-bottom: 1px solid var(--color-border);
  }

  td {
    padding: 7px 10px;
    border-bottom: 1px solid var(--color-border);
    color: var(--color-text-secondary);
    overflow-wrap: anywhere;
  }

  tr:last-child td { border-bottom: none; }
  tr.high-lag { background: color-mix(in srgb, var(--color-danger) 6%, transparent); }

  td code {
    font-family: var(--font-mono);
    font-size: 12px;
    color: var(--color-text-primary);
  }

  .num { text-align: right; font-variant-numeric: tabular-nums; }</style>
