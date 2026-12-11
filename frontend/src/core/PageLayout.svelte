<div class="page-layout">
  <slot name="toolbar" />
  <div class="page-main">
    <slot />
  </div>
</div>

<style>
  .page-layout {
    display: flex;
    flex-direction: column;
    flex: 1;
    min-height: 0;
    width: 100%;
    color: var(--color-text-primary);
  }

  .page-main {
    display: flex;
    flex: 1;
    min-height: 0;
    overflow: hidden;
  }
</style>
