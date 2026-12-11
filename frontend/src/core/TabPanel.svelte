<script>
  export let id;
</script>

<div class="tab-body" role="tabpanel" id="panel-{id}" aria-labelledby="tab-{id}">
  <slot />
</div>

<style>
  .tab-body {
    flex: 1;
    min-height: 0;
    display: flex;
  }
</style>
