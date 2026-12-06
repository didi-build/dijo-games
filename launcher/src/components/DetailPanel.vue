<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import type { Game } from '../lib/catalog'
import { bestWithLabel, playersLabel } from '../lib/format'
import CoverImage from './CoverImage.vue'

const props = defineProps<{ game: Game; shelfName: string }>()
defineEmits<{ close: [] }>()

const root = ref<HTMLElement | null>(null)
const host = ref<HTMLAnchorElement | null>(null)
const players = computed(() => playersLabel(props.game.players))
const bestWith = computed(() => bestWithLabel(props.game.players))

onMounted(() => nextTick(() => host.value?.focus({ preventScroll: true })))
defineExpose({ root })
</script>

<template>
  <div class="backdrop" @click.self="$emit('close')">
    <div
      ref="root"
      class="panel"
      role="dialog"
      aria-modal="true"
      :aria-labelledby="`detail-${game.id}`"
      :data-detail="game.id"
    >
      <CoverImage class="art" :src="game.cover" :name="game.name" eager />
      <div class="info">
        <p class="shelf">{{ shelfName }}</p>
        <h2 :id="`detail-${game.id}`" class="name">{{ game.name }}</h2>
        <p class="blurb">{{ game.blurb }}</p>
        <ul class="facts">
          <li>{{ players }}</li>
          <li v-if="bestWith" class="best">{{ bestWith }}</li>
        </ul>
        <div class="actions" data-nav-row>
          <!-- A plain link: Host is a full page load into Doot. -->
          <a ref="host" class="btn primary" :href="game.host" data-nav-item data-host>Host</a>
          <button type="button" class="btn" data-nav-item data-back @click="$emit('close')">
            Back
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.backdrop {
  position: fixed;
  inset: 0;
  z-index: 10;
  display: grid;
  place-items: center;
  padding: var(--safe-y) var(--safe-x);
  background: rgba(8, 6, 10, 0.86);
  animation: fade var(--speed) ease-out;
}
.panel {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr);
  gap: 2.5rem;
  align-items: center;
  width: min(100%, 72rem);
  max-height: 100%;
  overflow: auto;
  padding: 2rem;
  border-radius: calc(var(--radius) * 2);
  background: var(--ground-raised);
  box-shadow: 0 1.5rem 4rem rgba(0, 0, 0, 0.6);
  animation: rise calc(var(--speed) * 1.5) ease-out;
}
.info {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  min-width: 0;
}
.shelf {
  margin: 0;
  color: var(--yellow);
  font-weight: 700;
  font-size: 1rem;
  text-transform: uppercase;
  letter-spacing: 0.08em;
}
.name {
  font-size: 3rem;
  font-weight: 800;
}
.blurb {
  margin: 0;
  font-size: 1.25rem;
  line-height: 1.4;
}
.facts {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin: 0.25rem 0 0;
  padding: 0;
  list-style: none;
}
.facts li {
  padding: 0.25rem 0.9rem;
  border-radius: 999px;
  border: 0.125rem solid var(--line);
  font-weight: 600;
}
.facts .best {
  border-color: var(--yellow);
  color: var(--yellow);
}
.actions {
  display: flex;
  gap: 1rem;
  margin-top: 1rem;
}
.btn {
  display: inline-grid;
  place-items: center;
  min-width: 8rem;
  min-height: 3.25rem;
  padding: 0.25rem 1.75rem;
  border-radius: 999px;
  border: 0.125rem solid var(--line);
  background: transparent;
  font-family: var(--font-display);
  font-weight: 800;
  font-size: 1.5rem;
  text-decoration: none;
  transition: transform var(--speed) ease-out;
}
.btn.primary {
  border-color: var(--orange);
  background: var(--orange);
  color: var(--on-accent);
}
.btn:focus {
  transform: scale(var(--focus-scale));
  outline-offset: 0.25rem;
}
@keyframes fade {
  from {
    opacity: 0;
  }
}
@keyframes rise {
  from {
    transform: translateY(1.5rem);
    opacity: 0;
  }
}
@media (max-width: 50rem), (orientation: portrait) {
  .panel {
    grid-template-columns: 1fr;
    gap: 1.25rem;
    padding: 1.25rem;
  }
  .name {
    font-size: 2.25rem;
  }
}
</style>
