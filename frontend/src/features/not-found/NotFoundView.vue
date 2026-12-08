<script setup lang="ts">
import { ArrowRight } from '@element-plus/icons-vue'
import { RouterLink } from 'vue-router'
</script>

<template>
  <section class="not-found">
    <p class="code fx-mono">404</p>
    <h2>This route has not been forged.</h2>
    <p class="copy">
      The page may have moved, or the feature is not part of the current sprint. The platform
      navigation lists everything that exists today.
    </p>
    <RouterLink to="/" class="home-link">
      Return to overview
      <el-icon :size="14"><ArrowRight /></el-icon>
    </RouterLink>
  </section>
</template>

<style scoped>
.not-found {
  max-width: 560px;
  padding: 54px 0 40px;
}

.code {
  font-size: 12px;
  letter-spacing: 0.28em;
  color: var(--fx-ember);
  text-transform: uppercase;
}

h2 {
  margin-top: 14px;
  font-size: clamp(30px, 4vw, 46px);
  letter-spacing: -0.04em;
  max-width: 16ch;
}

.copy {
  margin-top: 18px;
  color: var(--fx-muted);
  line-height: 1.7;
}

.home-link {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  margin-top: 26px;
  font-weight: 600;
  font-size: 14px;
  color: var(--fx-ember);
}
</style>
