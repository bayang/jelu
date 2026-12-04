<script setup lang="ts">

const props = defineProps<{
    isLogged: boolean,
    name: string,
    destination: string
}>();
</script>

<template>
  <router-link
    v-if="isLogged"
    class="is-drawer-close:tooltip is-drawer-close:tooltip-right font-sans text-base capitalize flex items-center gap-1"
    :data-tip="props.name"
    :to="{ name: props.destination }"
  >
    <slot name="icon" />
    <span class="is-drawer-close:hidden">{{ props.name }}</span>
  </router-link>
</template>

<style lang="scss"></style>
