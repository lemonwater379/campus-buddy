<template>
  <svg class="logo-mark" :width="size" :height="size" viewBox="0 0 64 64" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" role="img" aria-label="找个搭子 · 双笔成搭" focusable="false">
    <path d="M16 12V24H24" />
    <path d="M12 32H16V44A8 8 0 0 0 24 52" />
    <path d="M32 12H34A18 18 0 0 1 52 30V32" />
    <path d="M32 28V52H34A18 18 0 0 0 50.9706 40" />
  </svg>
</template>

<script setup>
defineProps({ size: { type: [Number, String], default: 36 } })
</script>
