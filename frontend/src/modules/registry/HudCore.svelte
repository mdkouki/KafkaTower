<script>
  import { createEventDispatcher } from 'svelte';
  import { fly } from 'svelte/transition';
  import { motionParams } from '../../core/motion.js';
  import ConsoleIdentity from '../ConsoleIdentity.svelte';
  import PillTabStack from '../PillTabStack.svelte';
  import HudPanel from './HudPanel.svelte';
  import AclGroupsPanel from './AclGroupsPanel.svelte';

  export let detail; // { principal, consumeTopics, produceTopics, consumerGroups, transactionalIds }
  export let clusterName;

  const DEFAULT_TAB = 'consume';
  const GROUPS_TAB = 'groups';

  const dispatch = createEventDispatcher();

  let activeTab = DEFAULT_TAB;
  // A fresh principal always opens on the first card rather than remembering
  // whatever was on top for the previously selected user.
  $: if (detail && detail.principal) activeTab = DEFAULT_TAB;

  $: categories = detail ? [
    { id: DEFAULT_TAB, label: 'Consume Topics', items: detail.consumeTopics, color: 'var(--color-accent)' },
    { id: 'produce', label: 'Produce Topics', items: detail.produceTopics, color: 'var(--color-warning)' },
    { id: GROUPS_TAB, label: 'Consumer Groups', items: detail.consumerGroups, color: 'var(--color-success)' },
    { id: 'txn', label: 'Transactional IDs', items: detail.transactionalIds, color: 'var(--color-info)' },
  ].map((category) => ({ ...category, count: category.items.length })) : [];

  function forwardViewGroup(e) {
    dispatch('viewgroup', e.detail);
  }

  function forwardCopied(e) {
    dispatch('copied', e.detail);
  }
</script>

{#if detail}
  {#key detail.principal}
    <div class="console" in:fly={motionParams({ y: 8, duration: 200 })}>
      <ConsoleIdentity text={detail.principal} on:copied={forwardCopied}>
        <svg slot="icon" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
          <circle cx="12" cy="8" r="4"/>
          <path d="M4 21v-1a8 8 0 0 1 16 0v1"/>
        </svg>
        <span translate="no">{clusterName}</span>
      </ConsoleIdentity>

      <PillTabStack tabs={categories} active={activeTab} label="ACL category" on:change={(e) => (activeTab = e.detail)} let:tab>
        {#if tab.id === GROUPS_TAB}
          <AclGroupsPanel
            title={tab.label}
            grants={tab.items}
            color={tab.color}
            {clusterName}
            on:viewgroup={forwardViewGroup}
          />
        {:else}
          <HudPanel
            title={tab.label}
            items={tab.items}
            color={tab.color}
            on:copied={forwardCopied}
          />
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
</style>
