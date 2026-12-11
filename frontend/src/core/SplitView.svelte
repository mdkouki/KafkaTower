<div class="split">
  <slot name="list" />
  <div class="detail-panel contain-scroll">
    <slot />
  </div>
</div>

<style>
  .split {
    display: flex;
    flex: 1;
    min-height: 0;
    width: 100%;
    overflow-y: auto;
  }

  .detail-panel {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    padding: 20px;
    gap: 12px;
  }

  @media (max-width: 720px) {
    .split { flex-direction: column; }
  }
</style>
