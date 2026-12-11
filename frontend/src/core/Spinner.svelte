<script>
  export let size = 30;
</script>

<span class="spinner" style:--spinner-size="{size}px" aria-hidden="true"></span>

<style>
  .spinner {
    display: inline-block;
    flex-shrink: 0;
    width: var(--spinner-size);
    height: var(--spinner-size);
    border: 3px solid var(--color-border);
    border-top-color: var(--color-accent);
    border-radius: 50%;
    animation: spin 0.8s linear infinite;
  }

  @keyframes spin { to { transform: rotate(360deg); } }

  @media (prefers-reduced-motion: reduce) {
    .spinner {
      animation: none;
      border-color: var(--color-accent);
    }
  }
</style>
