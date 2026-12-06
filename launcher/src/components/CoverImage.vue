<script setup lang="ts">
import { ref } from 'vue'

// Covers are 16:9 and lazy-loaded. If one is missing (say a custom game without art), a
// branded placeholder shows the name instead of a broken image.
defineProps<{ src: string; name: string; eager?: boolean }>()
const failed = ref(false)
</script>

<template>
  <div class="cover">
    <img
      v-if="!failed"
      :src="src"
      alt=""
      width="560"
      height="315"
      :loading="eager ? 'eager' : 'lazy'"
      decoding="async"
      @error="failed = true"
    />
    <div v-else class="placeholder" aria-hidden="true">{{ name }}</div>
  </div>
</template>

<style scoped>
.cover {
  position: relative;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  border-radius: var(--radius);
  background: linear-gradient(135deg, #2a2230, #1a1620);
}
img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.placeholder {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  padding: 1rem;
  text-align: center;
  font-family: var(--font-display);
  font-weight: 800;
  font-size: 1.5rem;
  color: var(--yellow);
  background: radial-gradient(circle at 30% 20%, rgba(255, 90, 54, 0.45), transparent 60%),
    linear-gradient(135deg, #2a2230, #17131b);
}
</style>
