<script setup lang="ts">
withDefaults(
  defineProps<{
    size?: number
    onDark?: boolean
  }>(),
  {
    size: 32,
    onDark: false,
  },
)
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 64 64"
    fill="none"
    aria-hidden="true"
    focusable="false"
  >
    <rect
      x="1"
      y="1"
      width="62"
      height="62"
      rx="14"
      :fill="onDark ? '#1c2027' : '#15181d'"
      :stroke="onDark ? '#3a404a' : 'none'"
      stroke-width="1.5"
    />
    <path
      d="M17 41.5 32 12l15 29.5-15 10L17 41.5Z"
      stroke="#f1eee7"
      stroke-width="3.1"
      stroke-linejoin="round"
    />
    <path d="M24 38h16l-3.5 7h-9L24 38Z" fill="#e8590c" />
    <path d="M45.5 14.5l2.1 5 5.1 2.1-5.1 2-2.1 5.2-2.1-5.2-5.1-2 5.1-2.1 2.1-5Z" fill="#f59f00" />
  </svg>
</template>
