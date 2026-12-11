<script>
  import { onMount, onDestroy } from 'svelte';
  import { readSseEvents } from '../../core/sse.js';
  import { formatDate, formatDateTime, formatNumber } from '../../core/format.js';
  import Spinner from '../../core/Spinner.svelte';

  export let clusterName;
  export let topic;
  export let partitionCount = 1;

  const API = '/api/topics/content';
  const qs = `clusterName=${encodeURIComponent(clusterName)}&topic=${encodeURIComponent(topic)}`;

  // ── format & schema ────────────────────────────────────────────────────────
  let format = 'JSON';
  let schema = null; // { format, messageName, updatedAt } | null
  let schemaFile = null;
  let messageName = '';
  let schemaBusy = false;
  let schemaError = null;
  $: needsSchema = format === 'AVRO' || format === 'PROTOBUF';
  $: schemaUsable = schema && schema.format === format;

  onMount(async () => {
    try {
      const res = await fetch(`${API}/schema?${qs}`);
      if (res.ok) {
        schema = await res.json();
        format = schema.format;
        messageName = schema.messageName || '';
      }
    } catch { /* no stored schema */ }
  });

  async function uploadSchema() {
    schemaBusy = true;
    schemaError = null;
    try {
      const form = new FormData();
      form.append('file', schemaFile);
      const extra = `&format=${format}` + (messageName ? `&messageName=${encodeURIComponent(messageName)}` : '');
      const res = await fetch(`${API}/schema?${qs}${extra}`, { method: 'PUT', body: form });
      if (!res.ok) throw new Error((await res.json().catch(() => ({}))).message || `HTTP ${res.status}`);
      schema = await res.json();
      schemaFile = null;
    } catch (e) {
      schemaError = e.message;
    } finally {
      schemaBusy = false;
    }
  }

  async function removeSchema() {
    if (!confirm('Remove the stored schema for this topic?')) return;
    await fetch(`${API}/schema?${qs}`, { method: 'DELETE' });
    schema = null;
  }

  // ── search ─────────────────────────────────────────────────────────────────
  let mode = 'filter'; // 'filter' | 'offset'
  let key = { op: 'EQUALS', text: '' };
  let header = { key: '', op: 'EQUALS', text: '' };
  let value = { op: 'CONTAINS', text: '' };
  let anywhere = { op: 'CONTAINS', text: '' };
  let matchCase = false;
  let fromTime = ''; // datetime-local, '' = no lower bound
  let toTime = '';
  const OPS = [['EQUALS', 'equals'], ['CONTAINS', 'contains'], ['REGEX', 'regex']];
  let partition = ''; // '' = any (filter mode)
  let offset = 0;
  let maxResults = 200;
  let count = 1;

  let rows = [];
  let expanded = new Set();
  let running = false;
  let progress = null; // { scanned, matched }
  let doneMessage = null;
  let refinement = null; // set when the topic is too large to search without narrowing
  let refineMessage = null;
  let error = null;
  let controller = null;

  function buildRequest() {
    const base = { clusterName, topic, format };
    if (mode === 'offset') {
      return { ...base, partition: Number(partition || 0), offset: Number(offset), maxResults: Number(count) };
    }
    const withCase = (filter) => (filter.text ? { ...filter, caseSensitive: matchCase } : null);
    const toMillis = (local) => (local ? new Date(local).getTime() : null);
    return {
      ...base,
      partition: partition === '' ? null : Number(partition),
      from: toMillis(fromTime),
      to: toMillis(toTime),
      text: withCase(anywhere),
      key: withCase(key),
      header: header.key || header.text ? { ...header, caseSensitive: matchCase } : null,
      value: withCase(value),
      maxResults: Number(maxResults),
    };
  }

  async function search() {
    controller?.abort();
    controller = new AbortController();
    rows = [];
    expanded = new Set();
    progress = doneMessage = error = refinement = refineMessage = null;
    running = true;
    try {
      const res = await fetch(`${API}/search`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(buildRequest()),
        signal: controller.signal,
      });
      if (res.status === 403) throw new Error('Reading topic content is not permitted for your role.');
      if (!res.ok) throw new Error((await res.json().catch(() => ({}))).message || `HTTP ${res.status}`);
      await readSseEvents(res, (data) => {
        const ev = JSON.parse(data);
        if (ev.type === 'records') rows = [...rows, ...ev.records];
        else if (ev.type === 'progress') progress = { scanned: ev.scanned, matched: ev.matched };
        else if (ev.type === 'done') { progress = { scanned: ev.scanned, matched: ev.matched }; doneMessage = ev.message || null; }
        else if (ev.type === 'refine') { refinement = ev.refinement; refineMessage = ev.message; }
        else if (ev.type === 'error') error = ev.message;
      });
    } catch (e) {
      if (e.name !== 'AbortError') error = e.message;
    } finally {
      running = false;
    }
  }

  function stop() {
    controller?.abort();
  }

  function searchPartition(p) {
    partition = p;
    search();
  }

  onDestroy(stop);

  // ── display helpers ────────────────────────────────────────────────────────
  const rowId = (r) => `${r.partition}:${r.offset}`;

  function toggle(r) {
    const id = rowId(r);
    expanded.has(id) ? expanded.delete(id) : expanded.add(id);
    expanded = expanded;
  }

  function pretty(text) {
    try { return JSON.stringify(JSON.parse(text), null, 2); } catch { return text; }
  }
</script>

<div class="flex flex-1 min-h-0 min-w-0 flex-col gap-3 overflow-y-auto">
  <!-- format + schema -->
  <div class="flex flex-wrap items-end gap-3">
    <fieldset class="fieldset">
      <legend class="fieldset-legend">Value format</legend>
      <select class="select select-sm" bind:value={format} aria-label="Value format">
        <option value="STRING">String</option>
        <option value="JSON">JSON</option>
        <option value="AVRO">Avro</option>
        <option value="PROTOBUF">Protobuf</option>
      </select>
    </fieldset>

    {#if needsSchema}
      <fieldset class="fieldset">
        <legend class="fieldset-legend">{format === 'AVRO' ? 'Schema (.avsc)' : 'Descriptor set (.desc)'}</legend>
        <input type="file" name="schemaFile" class="file-input file-input-sm" aria-label="Schema file"
               accept={format === 'AVRO' ? '.avsc,.json' : '.desc,.pb,.bin'}
               on:change={(e) => (schemaFile = e.target.files[0] || null)} />
      </fieldset>
      {#if format === 'PROTOBUF'}
        <fieldset class="fieldset">
          <legend class="fieldset-legend">Message name</legend>
          <input class="input input-sm" name="messageName" placeholder="e.g. shop.Order…" autocomplete="off" spellcheck="false" bind:value={messageName} />
        </fieldset>
      {/if}
      <button type="button" class="btn btn-sm" disabled={!schemaFile || schemaBusy} on:click={uploadSchema}>
        {#if schemaBusy}<Spinner size={14} />{/if}Upload Schema
      </button>
      {#if schemaUsable}
        <span class="badge badge-success badge-soft">Schema stored · {formatDate(schema.updatedAt)}</span>
        <button type="button" class="btn btn-ghost btn-xs" on:click={removeSchema}>Remove Schema</button>
      {:else}
        <span class="badge badge-warning badge-soft">No schema — values shown as plain text</span>
      {/if}
    {/if}
  </div>
  {#if schemaError}<div role="alert" class="alert alert-error alert-soft py-2 text-sm">{schemaError}</div>{/if}

  <!-- search form -->
  <div class="flex flex-col gap-2 rounded-box border border-base-300 p-3">
    <div class="join">
      <button type="button" class="btn btn-sm join-item" class:btn-primary={mode === 'filter'} aria-pressed={mode === 'filter'} on:click={() => (mode = 'filter')}>Search Content</button>
      <button type="button" class="btn btn-sm join-item" class:btn-primary={mode === 'offset'} aria-pressed={mode === 'offset'} on:click={() => (mode = 'offset')}>Partition &amp; Offset</button>
    </div>

    <form class="flex flex-col gap-2" on:submit|preventDefault={search}>
      {#if mode === 'filter'}
        <div class="flex flex-wrap items-center gap-2">
          <span class="w-16 text-sm opacity-70">Anywhere</span>
          <select class="select select-sm w-28" bind:value={anywhere.op} aria-label="Anywhere match">{#each OPS as [op, label]}<option value={op}>{label}</option>{/each}</select>
          <input class="input input-sm flex-1 min-w-40" name="anywhereText" placeholder="text in the key, any header or the value…" autocomplete="off" spellcheck="false" bind:value={anywhere.text} aria-label="Anywhere text" />
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <span class="w-16 text-sm opacity-70">Key</span>
          <select class="select select-sm w-28" bind:value={key.op} aria-label="Key match">{#each OPS as [op, label]}<option value={op}>{label}</option>{/each}</select>
          <input class="input input-sm flex-1 min-w-40" name="keyText" placeholder="key…" autocomplete="off" spellcheck="false" bind:value={key.text} aria-label="Key text" />
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <span class="w-16 text-sm opacity-70">Header</span>
          <input class="input input-sm w-40" name="headerKey" placeholder="header key (optional)…" autocomplete="off" spellcheck="false" bind:value={header.key} aria-label="Header key" />
          <select class="select select-sm w-28" bind:value={header.op} aria-label="Header value match">{#each OPS as [op, label]}<option value={op}>{label}</option>{/each}</select>
          <input class="input input-sm flex-1 min-w-40" name="headerValue" placeholder="header name or value (optional)…" autocomplete="off" spellcheck="false" bind:value={header.text} aria-label="Header value" />
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <span class="w-16 text-sm opacity-70">Value</span>
          <select class="select select-sm w-28" bind:value={value.op} aria-label="Value match">{#each OPS as [op, label]}<option value={op}>{label}</option>{/each}</select>
          <input class="input input-sm flex-1 min-w-40" name="valueText" placeholder="text in the (decoded) value…" autocomplete="off" spellcheck="false" bind:value={value.text} aria-label="Value text" />
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <span class="w-16 text-sm opacity-70">Scope</span>
          <select class="select select-sm w-36" bind:value={partition} aria-label="Partition">
            <option value="">All partitions</option>
            {#each Array(partitionCount) as _, p}<option value={p}>Partition {p}</option>{/each}
          </select>
          <label class="flex items-center gap-2 text-sm opacity-70">From
            <input type="datetime-local" name="fromTime" autocomplete="off" class="input input-sm" bind:value={fromTime} />
          </label>
          <label class="flex items-center gap-2 text-sm opacity-70">To
            <input type="datetime-local" name="toTime" autocomplete="off" class="input input-sm" bind:value={toTime} />
          </label>
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <span class="w-16 text-sm opacity-70">Options</span>
          <label class="flex items-center gap-2 text-sm opacity-70">
            <input type="checkbox" name="matchCase" class="checkbox checkbox-sm" bind:checked={matchCase} /> Match case
          </label>
          <label class="flex items-center gap-2 text-sm opacity-70">Max results
            <input type="number" name="maxResults" min="1" max="1000" autocomplete="off" class="input input-sm w-24" bind:value={maxResults} />
          </label>
          <span class="text-xs opacity-70">Newest records first. All filled fields must match.</span>
        </div>
      {:else}
        <div class="flex flex-wrap items-center gap-2">
          <select class="select select-sm w-36" bind:value={partition} aria-label="Partition">
            {#each Array(partitionCount) as _, p}<option value={p}>Partition {p}</option>{/each}
          </select>
          <label class="flex items-center gap-2 text-sm opacity-70">Offset
            <input type="number" name="offset" min="0" autocomplete="off" class="input input-sm w-32" bind:value={offset} />
          </label>
          <label class="flex items-center gap-2 text-sm opacity-70">Records
            <input type="number" name="recordCount" min="1" max="1000" autocomplete="off" class="input input-sm w-24" bind:value={count} />
          </label>
        </div>
      {/if}

      <div class="flex items-center gap-3">
        {#if running}
          <button type="button" class="btn btn-sm btn-error" on:click={stop}>Stop</button>
        {:else}
          <button type="submit" class="btn btn-sm btn-primary">Search</button>
        {/if}
        <span class="text-sm opacity-70" aria-live="polite">
          {#if progress}Scanned {formatNumber(progress.scanned)} · matched {formatNumber(progress.matched)}{/if}
          {#if doneMessage} · {doneMessage}{/if}
        </span>
      </div>
      {#if running}<progress class="progress progress-primary w-full" aria-label="Searching…"></progress>{/if}
    </form>
  </div>

  {#if error}<div role="alert" class="alert alert-error alert-soft py-2 text-sm">{error}</div>{/if}

  {#if refinement}
    <div role="alert" class="alert alert-warning alert-soft flex-col items-start gap-2 text-sm">
      <span>{refineMessage}</span>
      <ul class="list-disc pl-5">
        {#each refinement.suggestions as suggestion}<li>{suggestion}</li>{/each}
      </ul>
      <table class="table table-xs w-auto">
        <thead><tr><th>Part.</th><th>Records</th><th>Oldest</th><th>Newest</th><th></th></tr></thead>
        <tbody>
          {#each refinement.partitions as p (p.partition)}
            <tr>
              <td>{p.partition}</td>
              <td>{formatNumber(p.records)}</td>
              <td class="whitespace-nowrap">{p.oldestTimestamp ? formatDateTime(p.oldestTimestamp) : '—'}</td>
              <td class="whitespace-nowrap">{p.newestTimestamp ? formatDateTime(p.newestTimestamp) : '—'}</td>
              <td><button type="button" class="btn btn-xs" on:click={() => searchPartition(p.partition)}>Search this partition</button></td>
            </tr>
          {/each}
        </tbody>
      </table>
    </div>
  {/if}

  <!-- results -->
  {#if rows.length}
    <div class="overflow-x-auto rounded-box border border-base-300">
      <table class="table table-xs table-pin-rows">
        <thead>
          <tr><th>Part.</th><th>Offset</th><th>Time</th><th>Key</th><th>Value</th></tr>
        </thead>
        <tbody>
          {#each rows as r (rowId(r))}
            <tr class="hover cursor-pointer" tabindex="0" aria-expanded={expanded.has(rowId(r))}
                on:click={() => toggle(r)} on:keydown={(e) => (e.key === 'Enter' || e.key === ' ') && (e.preventDefault(), toggle(r))}>
              <td>{r.partition}</td>
              <td class="font-mono">{r.offset}</td>
              <td class="whitespace-nowrap">{formatDateTime(r.timestamp)}</td>
              <td class="font-mono max-w-48 truncate" title={r.key ?? ''}>{r.key ?? ''}</td>
              <td class="font-mono max-w-xl truncate" title={r.value ?? ''}>
                {#if r.value === null}<span class="badge badge-ghost badge-sm">tombstone</span>{:else}{r.value}{/if}
                {#if r.headers.length}<span class="badge badge-outline badge-sm ml-1">{r.headers.length} hdr</span>{/if}
                {#if needsSchema && !r.decoded}<span class="badge badge-warning badge-soft badge-sm ml-1">raw</span>{/if}
              </td>
            </tr>
            {#if expanded.has(rowId(r))}
              <tr>
                <td colspan="5" class="bg-base-200">
                  {#if r.headers.length}
                    <div class="mb-2 flex flex-wrap gap-1">
                      {#each r.headers as h}<span class="badge badge-outline h-auto py-1 font-mono break-all">{h.key}={h.value}</span>{/each}
                    </div>
                  {/if}
                  <pre class="max-h-80 overflow-auto whitespace-pre-wrap break-all text-xs">{r.value === null ? '(null value)' : pretty(r.value)}</pre>
                  {#if r.truncated}<span class="badge badge-warning badge-soft badge-sm">truncated at 64 KB</span>{/if}
                </td>
              </tr>
            {/if}
          {/each}
        </tbody>
      </table>
    </div>
  {:else if !running && progress}
    <p class="text-sm opacity-70">No matching records.</p>
  {/if}
</div>
