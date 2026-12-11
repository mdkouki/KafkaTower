<script>
  export let size = 26;
</script>

<svg class="logo" width={size} height={size} viewBox="0 0 28 28" fill="none" aria-hidden="true">
  <rect width="28" height="28" rx="8" fill="var(--color-accent)"/>
  <rect x="9" y="12" width="10" height="11" rx="1" fill="var(--color-on-accent)"/>
  <rect x="9" y="9" width="2.4" height="3" fill="var(--color-on-accent)"/>
  <rect x="12.8" y="9" width="2.4" height="3" fill="var(--color-on-accent)"/>
  <rect x="16.6" y="9" width="2.4" height="3" fill="var(--color-on-accent)"/>
  <rect x="13" y="16" width="2" height="3" fill="var(--color-accent)"/>
  <line x1="14" y1="9" x2="14" y2="5" stroke="var(--color-on-accent)" stroke-width="1.3" stroke-linecap="round"/>
  <circle cx="14" cy="5" r="1" fill="var(--color-on-accent)"/>
</svg>

<style>
  .logo { flex-shrink: 0; }
</style>
