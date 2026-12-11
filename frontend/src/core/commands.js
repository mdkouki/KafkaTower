import { derived, writable } from 'svelte/store';

const DEFAULT_RESULT_LIMIT = 50;

export const paletteOpen = writable(false);

const commandsBySource = writable({});

/** Replaces everything one source (a page or the shell) contributes to the command palette. */
export function registerCommands(sourceId, commands) {
  commandsBySource.update((all) => ({ ...all, [sourceId]: commands }));
}

export function unregisterCommands(sourceId) {
  commandsBySource.update(({ [sourceId]: _removed, ...rest }) => rest);
}

export const commands = derived(commandsBySource, (all) => Object.values(all).flat());

/** Prefix matches first, then substring matches, each in registration order. */
export function filterCommands(allCommands, query, limit = DEFAULT_RESULT_LIMIT) {
  const needle = query.trim().toLowerCase();
  if (!needle) return allCommands.slice(0, limit);
  const prefix = [];
  const infix = [];
  for (const command of allCommands) {
    const label = command.label.toLowerCase();
    if (label.startsWith(needle)) prefix.push(command);
    else if (label.includes(needle)) infix.push(command);
  }
  return [...prefix, ...infix].slice(0, limit);
}
