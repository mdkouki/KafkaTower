import { get } from 'svelte/store';
import { beforeEach, describe, expect, it } from 'vitest';
import { commands, filterCommands, registerCommands, unregisterCommands } from './commands.js';

const command = (label) => ({ id: label, label, run: () => {} });
const labels = (list) => list.map((c) => c.label);

describe('filterCommands', () => {
  const all = ['Open topic orders', 'Go to Topics', 'Settings', 'Topic: payments'].map(command);

  it('returns everything up to the limit for an empty query', () => {
    expect(filterCommands(all, '  ', 2)).toHaveLength(2);
  });

  it('lists prefix matches before substring matches', () => {
    expect(labels(filterCommands(all, 'topic'))).toEqual(['Topic: payments', 'Open topic orders', 'Go to Topics']);
  });

  it('matches case-insensitively and excludes non-matches', () => {
    expect(labels(filterCommands(all, 'SETT'))).toEqual(['Settings']);
    expect(filterCommands(all, 'zzz')).toEqual([]);
  });

  it('caps the number of results', () => {
    const many = Array.from({ length: 200 }, (_, i) => command(`topic-${i}`));
    expect(filterCommands(many, 'topic', 10)).toHaveLength(10);
  });
});

describe('command registry', () => {
  beforeEach(() => {
    unregisterCommands('a');
    unregisterCommands('b');
  });

  it('merges commands of all sources', () => {
    registerCommands('a', [command('one')]);
    registerCommands('b', [command('two')]);
    expect(labels(get(commands))).toEqual(['one', 'two']);
  });

  it('replaces a source on re-register and drops it on unregister', () => {
    registerCommands('a', [command('one')]);
    registerCommands('a', [command('uno')]);
    expect(labels(get(commands))).toEqual(['uno']);
    unregisterCommands('a');
    expect(get(commands)).toEqual([]);
  });
});
