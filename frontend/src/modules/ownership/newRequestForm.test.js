import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const form = readFileSync(join(process.cwd(), 'src/modules/ownership/NewRequestForm.svelte'), 'utf8');

describe('NewRequestForm topic choices', () => {
  it('come from the unfiltered topic-names endpoint', () => {
    expect(form).toContain('/api/ownership/topic-names?cluster=');
  });

  it('no longer read the access-filtered topic list', () => {
    expect(form).not.toContain('/api/topics');
  });
});
