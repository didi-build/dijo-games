<script setup lang="ts">
import { PLAYER_CHIPS } from '../lib/filter'

defineProps<{ chipId: string }>()
defineEmits<{ chip: [id: string]; surprise: [] }>()
</script>

<template>
  <header class="top">
    <h1 class="brand"><span class="dijo">dijo</span> games</h1>
    <div class="controls" data-nav-row>
      <div class="chips" role="group" aria-label="How many players?">
        <span class="label" aria-hidden="true">Players</span>
        <button
          v-for="chip in PLAYER_CHIPS"
          :key="chip.id"
          type="button"
          class="chip"
          :class="{ on: chip.id === chipId }"
          data-nav-item
          :data-chip="chip.id"
          :aria-pressed="chip.id === chipId"
          :aria-label="chip.range ? `${chip.label} players` : 'Any number of players'"
          @click="$emit('chip', chip.id)"
        >
          {{ chip.label }}
        </button>
      </div>
      <button type="button" class="surprise" data-nav-item data-surprise @click="$emit('surprise')">
        Surprise Us!
      </button>
    </div>
  </header>
</template>

<style scoped>
.top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 1rem 2rem;
  padding: var(--safe-y) var(--safe-x) 0;
}
.brand {
  font-size: 2.5rem;
  font-weight: 800;
  letter-spacing: -0.01em;
}
.dijo {
  color: var(--orange);
}
.controls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 1rem 2rem;
}
.chips {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
}
.label {
  color: var(--ink-muted);
  font-weight: 600;
  margin-right: 0.25rem;
}
.chip,
.surprise {
  min-width: 3.25rem;
  min-height: 2.75rem;
  padding: 0.25rem 1.1rem;
  border-radius: 999px;
  font-weight: 700;
  font-size: 1.125rem;
  transition: transform var(--speed) ease-out, background-color var(--speed);
}
.chip {
  border: 0.125rem solid var(--line);
  background: transparent;
}
.chip.on {
  background: var(--orange);
  border-color: var(--orange);
  color: var(--on-accent);
}
.surprise {
  border: 0;
  padding-inline: 1.5rem;
  background: var(--yellow);
  color: var(--on-accent);
  font-family: var(--font-display);
  font-weight: 800;
  font-size: 1.25rem;
}
.chip:focus,
.surprise:focus {
  transform: scale(var(--focus-scale));
  outline-offset: 0.25rem;
}
.surprise:focus {
  outline-color: var(--ink);
}
@media (hover: hover) {
  .chip:not(.on):hover {
    border-color: var(--ink);
  }
}
</style>
