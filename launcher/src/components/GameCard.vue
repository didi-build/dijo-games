<script setup lang="ts">
import { computed } from 'vue'
import type { Game } from '../lib/catalog'
import { playersLabel } from '../lib/format'
import CoverImage from './CoverImage.vue'

const props = defineProps<{ game: Game; size: 'hero' | 'card'; eager?: boolean }>()
defineEmits<{ open: [game: Game] }>()
const players = computed(() => playersLabel(props.game.players))
</script>

<template>
  <button
    type="button"
    class="tile"
    :class="size"
    data-nav-item
    :data-game-id="game.id"
    :data-min="game.players.min"
    :data-max="game.players.max ?? ''"
    :aria-label="`${game.name}, ${players}`"
    @click="$emit('open', game)"
  >
    <CoverImage :src="game.cover" :name="game.name" :eager="eager" />
    <span v-if="size === 'hero'" class="hero-text">
      <span class="name">{{ game.name }}</span>
      <span class="blurb">{{ game.blurb }}</span>
      <span class="meta">{{ players }}</span>
    </span>
    <span v-else class="caption">
      <span class="name">{{ game.name }}</span>
      <span class="meta">{{ players }}</span>
    </span>
  </button>
</template>

<style scoped>
.tile {
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0;
  border: 0;
  border-radius: var(--radius);
  background: none;
  text-align: left;
  transition: transform var(--speed) ease-out;
}
.tile:focus {
  transform: scale(var(--focus-scale));
  outline-offset: 0.25rem;
}
.tile:focus .name {
  color: var(--yellow);
}

.card {
  width: 15rem;
}
.caption {
  display: flex;
  flex-direction: column;
  padding: 0 0.25rem;
}
.caption .name {
  font-weight: 700;
  font-size: 1.125rem;
  line-height: 1.25;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.meta {
  font-size: 1rem;
  color: var(--ink-muted);
}

.hero {
  position: relative;
  width: min(30rem, 85vw);
}
.hero-text {
  position: absolute;
  inset: auto 0 0 0;
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  padding: 3rem 1.25rem 1rem;
  border-radius: 0 0 var(--radius) var(--radius);
  background: linear-gradient(to top, rgba(12, 10, 15, 0.97) 45%, rgba(12, 10, 15, 0.75) 75%, rgba(12, 10, 15, 0));
}
.hero .name {
  font-family: var(--font-display);
  font-weight: 800;
  font-size: 2rem;
  line-height: 1;
}
.hero .blurb {
  font-size: 1rem;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.hero .meta {
  color: var(--yellow);
  font-weight: 600;
}
</style>
