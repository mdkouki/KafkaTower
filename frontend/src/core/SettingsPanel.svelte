<script>
  import { createEventDispatcher } from 'svelte';
  import { fade, fly } from 'svelte/transition';
  import { motionParams } from './motion.js';
  import { modal } from './modal.js';
  import TabBar from './TabBar.svelte';
  import LlmSettingsTab from './LlmSettingsTab.svelte';
  import KafkaSettingsTab from './KafkaSettingsTab.svelte';
  import OpenSearchSettingsTab from './OpenSearchSettingsTab.svelte';
  import MetricsSettingsTab from './MetricsSettingsTab.svelte';
  import SecuritySettingsTab from './SecuritySettingsTab.svelte';
  import AgentSettingsTab from './AgentSettingsTab.svelte';
  import TracingSettingsTab from './TracingSettingsTab.svelte';
  import OwnershipSettingsTab from './OwnershipSettingsTab.svelte';

  const dispatch = createEventDispatcher();
  const close = () => dispatch('close');

  const tabs = [
    { id: 'llm', label: 'LLM' },
    { id: 'kafka', label: 'Kafka' },
    { id: 'opensearch', label: 'OpenSearch' },
    { id: 'metrics', label: 'Metrics' },
    { id: 'security', label: 'Security' },
    { id: 'agent', label: 'Agent' },
    { id: 'tracing', label: 'Tracing' },
    { id: 'ownership', label: 'Ownership' },
  ];
  let active = 'llm';
  let restarting = false;
  let error = null;

  // The backend restarts its Spring context to apply the settings. The public start page is
  // unreachable while it is down; once it answers again, reload (sessions do not survive a restart).
  async function waitForRestart() {
    restarting = true;
    let wentDown = false;
    const startedAt = Date.now();
    while (Date.now() - startedAt < 120000) {
      await new Promise(r => setTimeout(r, 1500));
      try {
        const res = await fetch('/', { cache: 'no-store' });
        if (res.ok && (wentDown || Date.now() - startedAt > 8000)) {
          window.location.reload();
          return;
        }
      } catch {
        wentDown = true;
      }
    }
    restarting = false;
    error = 'The application did not come back within 2 minutes. Check the server logs.';
  }
</script>

<div
  class="panel-overlay contain-scroll"
  on:click|self={close}
  role="presentation"
  transition:fade={motionParams({ duration: 180 })}
>
  <div
    class="panel"
    role="dialog"
    aria-modal="true"
    aria-label="Settings"
    use:modal={close}
    transition:fly={motionParams({ x: 40, duration: 240 })}
  >
    <div class="panel-header">
      <h2>Settings</h2>
      <button type="button" class="close-btn" on:click={close} aria-label="Close Settings">
        <svg aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5">
          <line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>
        </svg>
      </button>
    </div>

    <div class="tabs-scroller">
      <TabBar {tabs} {active} label="Settings sections" on:change={e => (active = e.detail)} />
    </div>

    <div class="panel-body contain-scroll" role="tabpanel" id="panel-{active}" aria-labelledby="tab-{active}">
      {#if restarting}
        <p class="msg success" role="status">Restarting the application… this page reloads when it is back.</p>
      {/if}
      {#if error}<p class="msg error" role="alert">{error}</p>{/if}
      {#if active === 'llm'}
        <LlmSettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else if active === 'kafka'}
        <KafkaSettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else if active === 'opensearch'}
        <OpenSearchSettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else if active === 'metrics'}
        <MetricsSettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else if active === 'security'}
        <SecuritySettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else if active === 'agent'}
        <AgentSettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else if active === 'tracing'}
        <TracingSettingsTab busy={restarting} on:restart={waitForRestart} />
      {:else}
        <OwnershipSettingsTab busy={restarting} on:restart={waitForRestart} />
      {/if}
    </div>
  </div>
</div>

<style>
  .panel-overlay {
    position: fixed;
    inset: 0;
    background: var(--scrim);
    backdrop-filter: blur(4px);
    z-index: var(--z-overlay);
    display: flex;
    align-items: flex-start;
    justify-content: flex-end;
  }
  .panel {
    background: var(--glass-bg);
    backdrop-filter: blur(var(--glass-blur));
    border-left: 1px solid var(--glass-border);
    width: 440px;
    max-width: 100vw;
    height: 100dvh;
    display: flex;
    flex-direction: column;
    box-shadow: var(--shadow-lg), var(--highlight-top);
  }
  .panel-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 16px 20px;
    border-bottom: 1px solid var(--color-border);
  }
  .panel-header h2 {
    font-size: 15px;
    font-weight: 600;
    color: var(--color-text-primary);
    margin: 0;
  }
  .close-btn {
    background: none;
    border: none;
    cursor: pointer;
    color: var(--color-text-muted);
    padding: 4px;
    display: flex;
    border-radius: var(--radius-sm);
    transition: background var(--duration-fast) ease, color var(--duration-fast) ease, transform var(--duration-fast) var(--ease-spring);
  }
  .close-btn:hover { background: var(--color-surface-hover); color: var(--color-text-primary); transform: scale(1.08); }
  .close-btn:active { transform: scale(0.92); }

  .tabs-scroller { padding: 0 12px; overflow-x: auto; flex-shrink: 0; }
  .tabs-scroller :global(.tabs) { flex-wrap: nowrap; }
  .tabs-scroller :global(.tab) { flex-shrink: 0; white-space: nowrap; }

  .panel-body {
    padding: 20px;
    overflow-y: auto;
    flex: 1;
    display: flex;
    flex-direction: column;
    gap: 16px;
  }

  .panel-body :global(.settings-form) { display: flex; flex-direction: column; gap: 16px; padding-bottom: 72px; /* clear of the floating chat button */ }
  .panel-body :global(.section-hint) {
    font-size: 12px;
    color: var(--color-text-secondary);
    margin: 0;
    line-height: 1.5;
    background: var(--color-surface-hover);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    padding: 10px 12px;
  }

  .panel-body :global(.field) {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .panel-body :global(.field label),
  .panel-body :global(.field .field-label) {
    font-size: 12px;
    font-weight: 500;
    color: var(--color-text-secondary);
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .panel-body :global(.current-value) {
    font-size: 12px;
    color: var(--color-text-secondary);
    margin: 0;
  }
  .panel-body :global(.current-value code) {
    font-family: var(--font-mono);
    color: var(--color-text-primary);
    overflow-wrap: anywhere;
  }
  .panel-body :global(.field input),
  .panel-body :global(.field textarea),
  .panel-body :global(.field select) {
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    padding: 8px 10px;
    font-size: 13px;
    color: var(--color-text-primary);
    width: 100%;
    box-sizing: border-box;
    transition: border-color var(--duration-base) ease, box-shadow var(--duration-base) ease;
  }
  .panel-body :global(.field input:focus-visible),
  .panel-body :global(.field textarea:focus-visible),
  .panel-body :global(.field select:focus-visible) {
    border-color: var(--color-accent);
    box-shadow: 0 0 0 3px var(--color-accent-light);
  }

  .panel-body :global(.msg) {
    font-size: 12px;
    padding: 8px 12px;
    border-radius: 6px;
    margin: 0;
    overflow-wrap: anywhere;
  }
  .panel-body :global(.msg.error) { background: var(--color-danger-soft); color: var(--color-danger); border: 1px solid var(--color-danger-border); }
  .panel-body :global(.msg.success) {
    background: var(--color-success-soft);
    color: var(--color-success);
    border: 1px solid color-mix(in srgb, var(--color-success) 30%, transparent);
  }

  .panel-body :global(.actions) { display: flex; justify-content: flex-end; }
  .panel-body :global(.btn-save) {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    background: var(--gradient-accent);
    color: var(--color-on-accent);
    border: none;
    border-radius: var(--radius-md);
    padding: 8px 20px;
    font-size: 13px;
    font-weight: 500;
    cursor: pointer;
    transition: transform var(--duration-fast) var(--ease-spring), box-shadow var(--duration-base) ease, opacity var(--duration-base) ease;
  }
  .panel-body :global(.btn-save:hover:not(:disabled)) { box-shadow: var(--shadow-glow); transform: translateY(-1px); }
  .panel-body :global(.btn-save:active:not(:disabled)) { transform: translateY(0) scale(0.97); }
  .panel-body :global(.btn-save:disabled) { opacity: 0.5; cursor: not-allowed; }

  .panel-body :global(.enable-row input[type="checkbox"]) {
    width: 16px; height: 16px; padding: 0; margin: 0; flex: none; accent-color: var(--color-accent);
    appearance: auto; -webkit-appearance: checkbox;
  }
  .panel-body :global(.enable-row) { display: flex; align-items: center; gap: 8px; font-size: 13px; color: var(--color-text-primary); }
  .panel-body :global(.cluster) {
    border: 1px solid var(--color-border); border-radius: var(--radius-md); padding: 12px;
    display: flex; flex-direction: column; gap: 12px; margin: 0; min-width: 0;
  }
  .panel-body :global(.cluster legend) { font-size: 12px; font-weight: 600; color: var(--color-text-primary); padding: 0 6px; }
  .panel-body :global(.text-btn) {
    background: none; border: none; padding: 0; cursor: pointer; font-size: 12px; color: var(--color-accent);
    text-decoration: underline; align-self: flex-start;
  }
  .panel-body :global(.text-btn.danger) { color: var(--color-danger); }
  .panel-body :global(.btn-secondary) {
    background: var(--color-surface-hover); color: var(--color-text-primary); border: 1px solid var(--color-border);
    border-radius: var(--radius-md); padding: 7px 14px; font-size: 12px; cursor: pointer; align-self: flex-start;
  }
</style>
