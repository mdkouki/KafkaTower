<script>
  import { tick } from 'svelte';
  import { fade, scale } from 'svelte/transition';
  import { motionParams } from './motion.js';
  import { modal } from './modal.js';
  import { commands, filterCommands, paletteOpen } from './commands.js';

  let query = '';
  let activeIndex = 0;

  $: results = filterCommands($commands, query);
  $: query, (activeIndex = 0);
  $: if (!$paletteOpen) query = '';

  const optionId = (index) => `palette-option-${index}`;

  function close() {
    paletteOpen.set(false);
  }

  function run(command) {
    close();
    command.run();
  }

  async function moveActive(step) {
    if (results.length === 0) return;
    activeIndex = (activeIndex + step + results.length) % results.length;
    await tick();
    document.getElementById(optionId(activeIndex))?.scrollIntoView({ block: 'nearest' });
  }

  function handleInputKeydown(event) {
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      moveActive(1);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      moveActive(-1);
    } else if (event.key === 'Enter' && results[activeIndex]) {
      event.preventDefault();
      run(results[activeIndex]);
    }
  }
</script>

{#if $paletteOpen}
  <div class="overlay contain-scroll" role="presentation" on:click|self={close} transition:fade={motionParams({ duration: 140 })}>
    <div
      class="palette"
      role="dialog"
      aria-modal="true"
      aria-label="Command palette"
      use:modal={close}
      transition:scale={motionParams({ start: 0.97, duration: 160 })}
    >
      <input
        class="palette-input"
        type="text"
        name="command-query"
        autocomplete="off"
        spellcheck="false"
        placeholder="Search pages, topics, principals, actions…"
        role="combobox"
        aria-label="Search commands"
        aria-expanded="true"
        aria-controls="palette-results"
        aria-autocomplete="list"
        aria-activedescendant={results.length > 0 ? optionId(activeIndex) : undefined}
        bind:value={query}
        on:keydown={handleInputKeydown}
      />
      <div id="palette-results" class="results contain-scroll" role="listbox" aria-label="Commands">
        {#each results as command, index (command.id)}
          <button
            type="button"
            role="option"
            id={optionId(index)}
            tabindex="-1"
            class="result"
            class:active={index === activeIndex}
            aria-selected={index === activeIndex}
            on:click={() => run(command)}
            on:mousemove={() => (activeIndex = index)}
          >
            <span class="result-label">{command.label}</span>
            {#if command.group}<span class="result-group">{command.group}</span>{/if}
          </button>
        {/each}
      </div>
      {#if results.length === 0}
        <p class="no-results" role="status">No commands match “{query}”</p>
      {/if}
      <p class="palette-hint" aria-hidden="true"><kbd>↑</kbd> <kbd>↓</kbd> to navigate · <kbd>Enter</kbd> to run · <kbd>Esc</kbd> to close</p>
    </div>
  </div>
{/if}

<style>
  .overlay {
    position: fixed;
    inset: 0;
    z-index: var(--z-overlay);
    display: flex;
    justify-content: center;
    align-items: flex-start;
    padding: 14vh 16px 16px;
    background: var(--scrim);
    backdrop-filter: blur(4px);
  }

  .palette {
    width: 100%;
    max-width: 560px;
    display: flex;
    flex-direction: column;
    max-height: 70dvh;
    background: var(--glass-bg);
    backdrop-filter: blur(var(--glass-blur));
    border: 1px solid var(--glass-border);
    border-radius: var(--radius-lg);
    box-shadow: var(--shadow-lg), var(--shadow-glow);
    overflow: hidden;
  }

  .palette-input {
    padding: 16px 18px;
    border: none;
    border-bottom: 1px solid var(--color-border);
    background: transparent;
    color: var(--color-text-primary);
    font-size: 15px;
    font-family: var(--font-sans);
  }
  .palette-input:focus-visible { outline-offset: -2px; }
  .palette-input::placeholder { color: var(--color-text-muted); }

  .results {
    overflow-y: auto;
    padding: 6px;
  }

  .result {
    width: 100%;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 9px 12px;
    border: none;
    border-radius: var(--radius-sm);
    background: transparent;
    color: var(--color-text-secondary);
    font-size: 13.5px;
    text-align: left;
    cursor: pointer;
  }
  .result.active {
    background: var(--color-accent-light);
    color: var(--color-text-primary);
    box-shadow: inset 2px 0 0 var(--color-accent);
  }

  .result-label {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .result-group {
    flex-shrink: 0;
    font-size: 11px;
    text-transform: uppercase;
    letter-spacing: 0.08em;
    color: var(--color-text-muted);
  }

  .no-results {
    padding: 18px;
    font-size: 13px;
    color: var(--color-text-muted);
    overflow-wrap: anywhere;
  }

  .palette-hint {
    padding: 8px 14px;
    border-top: 1px solid var(--color-border);
    font-size: 11px;
    color: var(--color-text-muted);
  }

  kbd {
    padding: 1px 5px;
    border: 1px solid var(--color-border-strong);
    border-radius: 4px;
    font-family: var(--font-mono);
  }
</style>
