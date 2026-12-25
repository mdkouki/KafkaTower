<script>
  import { LAG_SEVERITY, lagRatio } from './lag.js';

  export let value;
  export let max;
  export let severity = LAG_SEVERITY.OK;

  $: ratio = lagRatio(value, max);
</script>

<span class="lag-bar" data-severity={severity}>
  <slot />
  <span class="bar" aria-hidden="true" style:transform="scaleX({ratio})"></span>
</span>

<style>
  .lag-bar {
    --lag-color: var(--color-text-muted);
    position: relative;
    display: block;
    min-width: 72px;
    padding-bottom: 5px;
    font-family: var(--font-mono);
    color: var(--lag-color);
  }

  .lag-bar[data-severity='warn'] {
    --lag-color: var(--color-warning);
    font-weight: 700;
  }

  .lag-bar[data-severity='high'] {
    --lag-color: var(--color-danger);
    font-weight: 700;
  }

  /* Severity is also a shape, so it does not depend on telling the colours apart. */
  .lag-bar[data-severity='warn']::before { content: '▲ '; }
  .lag-bar[data-severity='high']::before { content: '✖ '; }

  .bar {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 0;
    height: 3px;
    border-radius: var(--radius-full);
    background: var(--lag-color);
    opacity: 0.8;
    transform-origin: left;
    transition: transform var(--duration-base) var(--ease-standard);
  }

  @media (prefers-reduced-motion: reduce) {
    .bar { transition: none; }
  }
</style>
