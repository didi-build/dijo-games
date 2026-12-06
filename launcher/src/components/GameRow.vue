<script setup lang="ts">
import type { Game } from '../lib/catalog'
import GameCard from './GameCard.vue'

defineProps<{
  id: string
  title: string
  games: Game[]
  size: 'hero' | 'card'
  /** The first card is where focus starts when the page loads. */
  isDefault?: boolean
  eager?: boolean
}>()
defineEmits<{ open: [game: Game] }>()
</script>

<template>
  <section class="row" :aria-labelledby="`row-${id}`" :data-shelf="id">
    <h2 :id="`row-${id}`" class="title">{{ title }}</h2>
    <div class="scroller" data-nav-row>
      <GameCard
        v-for="(game, i) in games"
        :key="game.id"
        :game="game"
        :size="size"
        :eager="eager"
        :data-nav-default="isDefault && i === 0 ? '' : undefined"
        @open="$emit('open', $event)"
      />
    </div>
  </section>
</template>

<style scoped>
.row {
  margin-top: 1.25rem;
}
.title {
  font-size: 1.5rem;
  font-weight: 700;
  padding-inline: var(--safe-x);
}
/* The scroller runs edge to edge so cards can peek past the safe margin, but scrolling
 * keeps the focused card inside it (scroll-padding). Vertical padding leaves room for the
 * focus ring and scale. */
.scroller {
  display: flex;
  gap: 1.25rem;
  overflow-x: auto;
  overflow-y: hidden;
  padding: 1rem var(--safe-x) 1.25rem;
  scroll-padding-inline: var(--safe-x);
  scrollbar-width: none;
  overscroll-behavior-x: contain;
}
.scroller::-webkit-scrollbar {
  display: none;
}
</style>
