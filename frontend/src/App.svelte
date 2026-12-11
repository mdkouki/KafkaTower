<script>
  import { onMount, onDestroy } from 'svelte';
  import { fade } from 'svelte/transition';
  import { motionParams } from './core/motion.js';
  import { authUser, authMode, initAuth, logout } from './core/auth.js';
  import { paletteOpen, registerCommands, unregisterCommands } from './core/commands.js';
  import { PARAM, readParam, writeParams } from './core/urlState.js';
  import { pages } from './modules/pages.js';
  import FeedbackPanel from './core/FeedbackPanel.svelte';
  import SettingsPanel from './core/SettingsPanel.svelte';
  import Chatbot from './core/Chatbot.svelte';
  import CommandPalette from './core/CommandPalette.svelte';
  import Login from './core/Login.svelte';
  import Logo from './core/Logo.svelte';
  import Spinner from './core/Spinner.svelte';

  const SHELL_COMMAND_SOURCE = 'shell';
  const PALETTE_SHORTCUT_KEY = 'k';
  const isApplePlatform = /Mac|iPhone|iPad/.test(navigator.platform);
  const paletteShortcutLabel = isApplePlatform ? '⌘\u00a0K' : 'Ctrl\u00a0K';

  let showFeedbackPanel = false;
  let showSettings = false;

  let menuItems = [];
  let selectedMenuKey = null;

  onMount(async () => {
    await initAuth();
    if ($authUser !== false) {
      await loadMenu();
    }
  });

  onDestroy(() => unregisterCommands(SHELL_COMMAND_SOURCE));

  async function loadMenu() {
    try {
      const res = await fetch('/api/ui/menu');
      if (res.status === 401 || res.status === 403) {
        authUser.set(false);
        return;
      }
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      menuItems = await res.json();
      if (menuItems.length > 0 && selectedMenuKey === null) {
        const requested = menuItems.find((item) => item.key === readParam(PARAM.PAGE));
        selectedMenuKey = (requested ?? menuItems[0]).key;
        writeParams({ [PARAM.PAGE]: selectedMenuKey });
      }
    } catch (e) {
      console.error('Failed to load menu:', e);
    }
  }

  function selectMenu(key) {
    if (key === selectedMenuKey) return;
    selectedMenuKey = key;
    writeParams({
      [PARAM.PAGE]: key,
      [PARAM.CLUSTER]: null,
      [PARAM.PRINCIPAL]: null,
      [PARAM.TOPIC]: null,
      [PARAM.TAB]: null
    });
  }

  function handleWindowKeydown(event) {
    if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === PALETTE_SHORTCUT_KEY) {
      event.preventDefault();
      paletteOpen.update((open) => !open);
    }
  }

  $: isAdmin = $authUser && $authUser.role === 'ADMIN';
  $: activePage = selectedMenuKey ? pages[selectedMenuKey] : null;
  $: activeLabel = menuItems.find((item) => item.key === selectedMenuKey)?.label ?? 'KafkaTower';

  $: if ($authUser) {
    registerCommands(SHELL_COMMAND_SOURCE, [
      ...menuItems.map((item) => ({
        id: `page:${item.key}`,
        label: `Go to ${item.label}`,
        group: 'Page',
        run: () => selectMenu(item.key)
      })),
      ...(isAdmin
        ? [
            { id: 'action:feedback', label: 'View Chat Feedback', group: 'Action', run: () => (showFeedbackPanel = true) },
            { id: 'action:settings', label: 'Open Settings', group: 'Action', run: () => (showSettings = true) }
          ]
        : []),
      { id: 'action:logout', label: 'Sign Out', group: 'Action', run: logout }
    ]);
  } else {
    unregisterCommands(SHELL_COMMAND_SOURCE);
  }

  function initials(name) {
    if (!name) return '?';
    return name.trim().slice(0, 2).toUpperCase();
  }
</script>

<svelte:window on:keydown={handleWindowKeydown} />

{#if $authUser === null}
  <div class="auth-loading" role="status" transition:fade={motionParams({ duration: 200 })}>
    <Spinner size={40} />
    <p>Authenticating…</p>
  </div>
{:else if $authUser === false}
  <Login authMode={$authMode} />
{:else}
<a class="skip-link" href="#main-content">Skip to main content</a>
<div class="shell">
  <aside class="sidebar">
    <div class="brand">
      <Logo />
      <div class="brand-text">
        <span class="brand-name" translate="no">KafkaTower</span>
        <span class="brand-sub">Kafka operations</span>
      </div>
    </div>

    <button
      type="button"
      class="search-trigger"
      aria-keyshortcuts="Control+K Meta+K"
      on:click={() => paletteOpen.set(true)}
    >
      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
      <span class="search-label">Search</span>
      <kbd>{paletteShortcutLabel}</kbd>
    </button>

    {#if menuItems.length > 1}
      <nav class="nav" aria-label="Pages">
        {#each menuItems as item (item.key)}
          <button
            type="button"
            class="nav-item"
            class:active={selectedMenuKey === item.key}
            aria-current={selectedMenuKey === item.key ? 'page' : undefined}
            on:click={() => selectMenu(item.key)}
          >{item.label}</button>
        {/each}
      </nav>
    {/if}

    <div class="sidebar-spacer"></div>

    <div class="sidebar-footer">
      {#if isAdmin}
        <button type="button" class="footer-item" class:active={showFeedbackPanel} on:click={() => (showFeedbackPanel = true)}>
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
            <path d="M14 9V5a3 3 0 0 0-3-3l-4 9v11h11.28a2 2 0 0 0 2-1.7l1.38-9a2 2 0 0 0-2-2.3H14z"/>
            <path d="M7 22H4a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2h3"/>
          </svg>
          <span>Feedback</span>
        </button>
        <button type="button" class="footer-item" class:active={showSettings} on:click={() => (showSettings = true)}>
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
            <line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/>
            <line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/>
            <line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/>
            <line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/>
          </svg>
          <span>Settings</span>
        </button>
      {/if}

      {#if $authUser}
        <div class="user-card">
          <span class="user-avatar" aria-hidden="true">{initials($authUser.username)}</span>
          <span class="user-name" translate="no">{$authUser.username}</span>
          <button type="button" class="logout-btn" on:click={logout} title="Sign Out" aria-label="Sign Out">
            <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
              <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/>
              <polyline points="16 17 21 12 16 7"/>
              <line x1="21" y1="12" x2="9" y2="12"/>
            </svg>
          </button>
        </div>
      {/if}
    </div>
  </aside>

  <main id="main-content" class="content" tabindex="-1">
    <h1 class="sr-only">{activeLabel}</h1>
    {#if activePage}
      <svelte:component this={activePage} />
    {/if}
  </main>

  <Chatbot />
</div>
{/if}

{#if showFeedbackPanel}
  <FeedbackPanel onClose={() => (showFeedbackPanel = false)} />
{/if}

{#if showSettings}
  <SettingsPanel on:close={() => (showSettings = false)} />
{/if}

<CommandPalette />

<style>
  .auth-loading {
    display: flex;
    justify-content: center;
    align-items: center;
    height: 100dvh;
    flex-direction: column;
    gap: 20px;
    background: var(--color-bg);
    color: var(--color-text-secondary);
  }

  .shell {
    position: relative;
    display: flex;
    height: 100dvh;
    overflow: hidden;
    background:
      radial-gradient(720px circle at 12% -8%, color-mix(in srgb, var(--color-accent) 11%, transparent), transparent 65%),
      radial-gradient(640px circle at 100% 100%, color-mix(in srgb, var(--color-accent-2) 8%, transparent), transparent 60%),
      var(--color-bg);
  }

  /* Faint grid, fading out from the top-left corner. Static, so no motion concerns. */
  .shell::before {
    content: "";
    position: absolute;
    inset: 0;
    pointer-events: none;
    background-image:
      linear-gradient(rgba(255, 255, 255, 0.03) 1px, transparent 1px),
      linear-gradient(90deg, rgba(255, 255, 255, 0.03) 1px, transparent 1px);
    background-size: 44px 44px;
    mask-image: radial-gradient(ellipse at 0% 0%, #000 0%, transparent 75%);
  }

  /* Sidebar */
  .sidebar {
    position: relative;
    width: 232px;
    flex-shrink: 0;
    display: flex;
    flex-direction: column;
    background: var(--glass-bg);
    backdrop-filter: blur(var(--glass-blur));
    border-right: 1px solid var(--color-border);
    box-shadow: var(--highlight-top);
    padding: 18px 14px;
    gap: 4px;
  }

  .brand {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 4px 6px 14px;
  }

  .brand-text {
    display: flex;
    flex-direction: column;
    line-height: 1.2;
    min-width: 0;
  }

  .brand-name {
    font-size: 14px;
    font-weight: 700;
    letter-spacing: 0.01em;
    color: var(--color-text-primary);
  }

  .brand-sub {
    font-size: 11px;
    text-transform: uppercase;
    letter-spacing: 0.1em;
    color: var(--color-text-muted);
  }

  .search-trigger {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 10px;
    padding: 8px 10px;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    background: var(--color-surface-sunken);
    color: var(--color-text-muted);
    font-size: 12.5px;
    cursor: pointer;
    transition: border-color var(--duration-fast) ease, color var(--duration-fast) ease;
  }
  .search-trigger:hover {
    border-color: var(--color-accent);
    color: var(--color-text-primary);
  }
  .search-label { flex: 1; text-align: left; }

  kbd {
    padding: 1px 6px;
    border: 1px solid var(--color-border-strong);
    border-radius: 4px;
    font-family: var(--font-mono);
    font-size: 11px;
    white-space: nowrap;
  }

  .nav {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  .nav-item {
    display: flex;
    align-items: center;
    padding: 9px 12px;
    border: none;
    background: transparent;
    border-radius: var(--radius-md);
    font-size: 13px;
    font-weight: 500;
    color: var(--color-text-secondary);
    text-align: left;
    cursor: pointer;
    transition: background var(--duration-fast) ease, color var(--duration-fast) ease;
  }

  .nav-item:hover {
    background: var(--color-surface-hover);
    color: var(--color-text-primary);
  }

  .nav-item.active {
    background: var(--color-accent-light);
    color: var(--color-accent);
    box-shadow: inset 2px 0 0 var(--color-accent), 0 0 18px -8px var(--color-accent);
  }

  .sidebar-spacer { flex: 1; }

  .sidebar-footer {
    display: flex;
    flex-direction: column;
    gap: 2px;
    border-top: 1px solid var(--color-border);
    padding-top: 10px;
  }

  .footer-item {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 12px;
    border: none;
    background: transparent;
    border-radius: var(--radius-md);
    font-size: 12.5px;
    font-weight: 500;
    color: var(--color-text-muted);
    cursor: pointer;
    transition: background var(--duration-fast) ease, color var(--duration-fast) ease;
  }

  .footer-item:hover,
  .footer-item.active {
    background: var(--color-surface-hover);
    color: var(--color-text-primary);
  }

  .user-card {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 10px 8px 2px;
    margin-top: 6px;
  }

  .user-avatar {
    width: 26px;
    height: 26px;
    border-radius: var(--radius-full);
    background: var(--gradient-accent);
    color: var(--color-on-accent);
    font-size: 11px;
    font-weight: 700;
    display: flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
  }

  .user-name {
    font-size: 12.5px;
    font-weight: 500;
    color: var(--color-text-secondary);
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .logout-btn {
    display: flex;
    align-items: center;
    justify-content: center;
    width: 28px;
    height: 28px;
    border: none;
    border-radius: var(--radius-sm);
    background: transparent;
    color: var(--color-text-muted);
    cursor: pointer;
    flex-shrink: 0;
    transition: background var(--duration-fast) ease, color var(--duration-fast) ease;
  }

  .logout-btn:hover {
    background: var(--color-surface-hover);
    color: var(--color-danger);
  }

  /* Content */
  .content {
    position: relative;
    flex: 1;
    min-width: 0;
    display: flex;
    overflow: hidden;
  }
  .content:focus { outline: none; }

  @media (max-width: 720px) {
    .shell { flex-direction: column; }
    .sidebar {
      width: 100%;
      flex-direction: row;
      align-items: center;
      padding: 8px 12px;
      gap: 10px;
      overflow-x: auto;
    }
    .brand { padding: 4px 8px 4px 0; border-right: 1px solid var(--color-border); }
    .brand-sub, .search-label, .search-trigger kbd { display: none; }
    .search-trigger { margin-bottom: 0; }
    .nav { flex-direction: row; }
    .sidebar-spacer { display: none; }
    .sidebar-footer { flex-direction: row; border-top: none; padding-top: 0; margin-left: auto; }
    .footer-item span { display: none; }
    .footer-item { padding: 8px; }
    .user-card { margin-top: 0; padding: 0; }
    .user-name { display: none; }
  }
</style>
