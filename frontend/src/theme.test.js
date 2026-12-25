import { describe, it, expect } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';

const SRC = join(process.cwd(), 'src');
const css = readFileSync(join(SRC, 'app.css'), 'utf8');

const WCAG_TEXT = 4.5;
const WCAG_UI = 3;
const MIN_FONT_PX = 12;
const MAX_MOTION_MS = 250;
const SOFT_TINT = 0.12;

/** Declarations of every custom property in app.css; later ones win, as in the cascade. */
function tokens() {
  const found = {};
  for (const [, name, value] of css.matchAll(/(--[\w-]+)\s*:\s*([^;]+);/g)) found[name] = value.trim();
  return found;
}
const TOKENS = tokens();

function resolve(name, seen = new Set()) {
  const value = TOKENS[name];
  if (value === undefined || seen.has(name)) throw new Error(`no value for ${name}`);
  const alias = value.match(/^var\((--[\w-]+)\)$/);
  return alias ? resolve(alias[1], new Set(seen).add(name)) : value;
}

const rgb = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));

function luminance(hex) {
  const [r, g, b] = rgb(hex).map((c) => {
    const v = c / 255;
    return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrast(a, b) {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

function tint(foreground, background, share) {
  const mixed = rgb(foreground).map((c, i) => Math.round(c * share + rgb(background)[i] * (1 - share)));
  return `#${mixed.map((c) => c.toString(16).padStart(2, '0')).join('')}`;
}

const color = (name) => resolve(name);

const SURFACES = ['--color-bg', '--color-surface', '--color-surface-raised', '--color-surface-hover', '--color-surface-sunken'];
const TEXTS = ['--color-text-primary', '--color-text-secondary', '--color-text-muted'];
const STATUSES = ['--color-success', '--color-warning', '--color-danger', '--color-accent', '--color-accent-2'];

function sourceFiles(dir = SRC) {
  return readdirSync(dir).flatMap((entry) => {
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) return sourceFiles(path);
    return /\.(svelte|js|css)$/.test(entry) && !entry.endsWith('.test.js') ? [path] : [];
  });
}

const FILES = sourceFiles().map((path) => ({ name: relative(SRC, path), text: readFileSync(path, 'utf8') }));

function offenders(pattern, files = FILES) {
  return files.flatMap(({ name, text }) => [...text.matchAll(pattern)].map((m) => `${name}: ${m[0]}`));
}

describe('contrast (WCAG AA)', () => {
  it.each(TEXTS.flatMap((text) => SURFACES.map((surface) => [text, surface])))('%s on %s is at least 4.5:1', (text, surface) => {
    expect(contrast(color(text), color(surface))).toBeGreaterThanOrEqual(WCAG_TEXT);
  });

  it.each(STATUSES.flatMap((status) => SURFACES.map((surface) => [status, surface])))('%s on %s is at least 4.5:1', (status, surface) => {
    expect(contrast(color(status), color(surface))).toBeGreaterThanOrEqual(WCAG_TEXT);
  });

  it.each(['--color-success', '--color-warning', '--color-danger'])('%s on its soft tint over a surface is at least 4.5:1', (status) => {
    for (const surface of SURFACES) {
      const ground = tint(color(status), color(surface), SOFT_TINT);
      expect(contrast(color(status), ground)).toBeGreaterThanOrEqual(WCAG_TEXT);
    }
  });

  it('on-accent text on the accent is at least 4.5:1, also on its hover colour', () => {
    expect(contrast(color('--color-on-accent'), color('--color-accent'))).toBeGreaterThanOrEqual(WCAG_TEXT);
    expect(contrast(color('--color-on-accent'), color('--color-accent-hover'))).toBeGreaterThanOrEqual(WCAG_TEXT);
  });

  it('each daisyUI content colour is readable on its colour', () => {
    for (const name of ['primary', 'secondary', 'accent', 'info', 'success', 'warning', 'error', 'neutral']) {
      expect(contrast(color(`--color-${name}-content`), color(`--color-${name}`)), name).toBeGreaterThanOrEqual(WCAG_TEXT);
    }
  });

  it('control boundaries and the focus indicator are at least 3:1 on every surface', () => {
    for (const surface of SURFACES) {
      expect(contrast(color('--color-border-strong'), color(surface)), surface).toBeGreaterThanOrEqual(WCAG_UI);
      expect(contrast(color('--color-accent'), color(surface)), surface).toBeGreaterThanOrEqual(WCAG_UI);
    }
  });
});

describe('softened surfaces', () => {
  const PURE = /^#(000|000000|fff|ffffff)$/i;

  it.each([...SURFACES, '--color-base-100', '--color-base-200', '--color-base-300', '--color-diagram-surface', '--color-neutral'])(
    '%s is neither pure black nor pure white',
    (name) => {
      expect(color(name)).not.toMatch(PURE);
    }
  );

  it('overlays are softened neutrals', () => {
    for (const name of ['--glass-bg', '--scrim']) {
      expect(TOKENS[name]).toMatch(/^rgba\(/);
      expect(TOKENS[name]).not.toMatch(/rgba\((0, 0, 0|255, 255, 255)/);
    }
  });

  it('no component paints a pure black or white surface', () => {
    expect(offenders(/background(-color)?:\s*(#fff(fff)?|#000(000)?|white|black)\b/gi)).toEqual([]);
  });

  it('the accent is toned down: no channel-saturated colour in the palette', () => {
    for (const name of ['--color-accent', '--color-accent-2', '--color-success', '--color-warning', '--color-danger']) {
      const channels = rgb(color(name));
      const saturation = (Math.max(...channels) - Math.min(...channels)) / Math.max(...channels);
      expect(saturation, name).toBeLessThan(0.5);
    }
  });
});

describe('no glow, spring or accent gradient', () => {
  it('--shadow-glow and --ease-spring are gone', () => {
    expect(offenders(/--shadow-glow|--ease-spring/g)).toEqual([]);
  });

  it('no box-shadow blurs a coloured accent', () => {
    expect(offenders(/box-shadow:[^;]*\d+px\s+-?\d+px\s+\d+px[^;]*(accent|--tab-color|primary|secondary)[^;]*;/g)).toEqual([]);
    expect(offenders(/box-shadow:[^;]*(accent|--tab-color)[^;]*\d+px\s+-?\d+px\s+\d+px[^;]*;/g)).toEqual([]);
  });

  it('--gradient-accent is gone', () => {
    expect(offenders(/--gradient-accent/g)).toEqual([]);
  });

  const GRADIENTS_ALLOWED_FOR_DATA_VISUALISATION = [];

  it('gradients only remain where they carry meaning', () => {
    const found = offenders(/(linear|radial|conic)-gradient\(/g).filter(
      (line) => !GRADIENTS_ALLOWED_FOR_DATA_VISUALISATION.some((allowed) => line.startsWith(allowed))
    );
    expect(found).toEqual([]);
  });
});

describe('motion', () => {
  const INFINITE_ALLOWED = ['core/Spinner.svelte', 'core/Chatbot.svelte'];

  it('only loading indicators repeat forever', () => {
    const repeating = offenders(/animation:[^;]*infinite[^;]*;/g).filter((line) => !INFINITE_ALLOWED.some((file) => line.startsWith(file)));
    expect(repeating).toEqual([]);
  });

  it('the chat only repeats its spinner and typing dots, and both stop under reduced motion', () => {
    const chat = FILES.find((file) => file.name === 'core/Chatbot.svelte').text;
    const repeating = [...chat.matchAll(/([.\w-]+(?: span)?)\s*\{[^}]*infinite/g)].map((m) => m[1]);
    expect(repeating.sort()).toEqual(['.send-spinner', '.typing-dots span']);
    expect(chat).toMatch(/prefers-reduced-motion[\s\S]*\.typing-dots span,\s*\.send-spinner\s*\{\s*animation: none/);
  });

  it('keeps the reduced-motion handling', () => {
    expect(css).toMatch(/prefers-reduced-motion: reduce[\s\S]*--duration-fast: 0ms/);
  });

  it('no animation or transition lasts longer than 250 ms', () => {
    const toMs = (value, unit) => (unit === 'ms' ? Number(value) : Number(value) * 1000);
    const longest = [];
    for (const { name, text } of FILES) {
      for (const [declaration] of text.matchAll(/(?:animation|transition)(?:-duration)?:[^;{}]*;/g)) {
        if (declaration.includes('infinite')) continue; // one cycle of a loading indicator, checked above
        for (const [, value, unit] of declaration.matchAll(/(?<![\w.-])(\d*\.?\d+)(ms|s)\b/g)) {
          if (toMs(value, unit) > MAX_MOTION_MS) longest.push(`${name}: ${declaration}`);
        }
      }
      for (const [call] of text.matchAll(/duration:\s*\d+/g)) {
        if (Number(call.match(/\d+/)[0]) > MAX_MOTION_MS) longest.push(`${name}: ${call}`);
      }
    }
    expect(longest).toEqual([]);
    expect(Number.parseInt(TOKENS['--duration-base'], 10)).toBeLessThanOrEqual(MAX_MOTION_MS);
  });

  it('no easing overshoots', () => {
    for (const [, curve] of css.matchAll(/cubic-bezier\(([^)]*)\)/g)) {
      const [, y1, , y2] = curve.split(',').map(Number);
      expect(y1).toBeLessThanOrEqual(1);
      expect(y1).toBeGreaterThanOrEqual(0);
      expect(y2).toBeLessThanOrEqual(1);
      expect(y2).toBeGreaterThanOrEqual(0);
    }
  });
});

describe('typography', () => {
  it('no font-size below 12px', () => {
    const small = [];
    for (const { name, text } of FILES) {
      for (const [, size, unit] of text.matchAll(/font-size:\s*(\d*\.?\d+)(px|rem|em)/g)) {
        const px = unit === 'px' ? Number(size) : Number(size) * 16;
        if (px < MIN_FONT_PX) small.push(`${name}: ${size}${unit}`);
      }
    }
    expect(small).toEqual([]);
  });

  it('keeps Inter for the interface and the mono font for data', () => {
    expect(TOKENS['--font-sans']).toMatch(/^'Inter Variable'/);
    expect(TOKENS['--font-mono']).toMatch(/^'JetBrains Mono Variable'/);
  });
});

describe('status cues beyond colour', () => {
  const read = (name) => FILES.find((file) => file.name === name).text;

  it('lag severity also shows a symbol', () => {
    const lagBar = read('modules/LagBar.svelte');
    expect(lagBar).toMatch(/data-severity='warn'\]::before \{ content: '▲ '/);
    expect(lagBar).toMatch(/data-severity='high'\]::before \{ content: '✖ '/);
  });

  it('an aged ownership request also shows a symbol', () => {
    expect(read('modules/ownership/OwnershipPage.svelte')).toMatch(/own-badge\.aged\)::before \{ content: '⚠ '/);
  });

  it('the live marker is accompanied by a text label', () => {
    expect(read('core/ClusterToolbar.svelte')).toMatch(/live-dot[^\n]*\n\s*Synced/);
  });

  it('the assistant status says online or typing in words', () => {
    const chat = read('core/Chatbot.svelte');
    expect(chat).toMatch(/status-dot typing"><\/span> typing…/);
    expect(chat).toMatch(/status-dot online"><\/span> online/);
  });
});
