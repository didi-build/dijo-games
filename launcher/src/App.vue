<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, watch } from 'vue'
import DetailPanel from './components/DetailPanel.vue'
import GameRow from './components/GameRow.vue'
import TopBar from './components/TopBar.vue'
import { useCatalog } from './composables/useCatalog'
import { focusDefault, focusItem, useSpatialNav } from './composables/useSpatialNav'
import type { Game } from './lib/catalog'
import { loadChipId, saveChipId } from './lib/chipMemory'
import { buildView, chipById } from './lib/filter'
import { pickSurprise } from './lib/surprise'

const { catalog, error, loading, load } = useCatalog()
// Restored from this tab's session, so "Pick another game" comes back to the same filter.
const chipId = ref(loadChipId())
watch(chipId, (id) => saveChipId(id))
const detail = shallowRef<Game | null>(null)
const lastSurprise = ref<string | null>(null)
const page = ref<HTMLElement | null>(null)
const dialog = ref<InstanceType<typeof DetailPanel> | null>(null)
let opener: HTMLElement | null = null

const view = computed(() => (catalog.value ? buildView(catalog.value, chipById(chipId.value)) : null))
const shelfName = computed(
  () => catalog.value?.shelves.find((s) => s.id === detail.value?.shelf)?.name ?? '',
)

function open(game: Game) {
  opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
  detail.value = game
}

function close() {
  detail.value = null
  nextTick(() => {
    if (opener?.isConnected) focusItem(opener)
    else focusDefault(page.value)
  })
}

function surprise() {
  const game = view.value && pickSurprise(view.value.all, lastSurprise.value)
  if (!game) return
  lastSurprise.value = game.id
  open(game)
}

useSpatialNav({
  scope: () => (detail.value ? (dialog.value?.root ?? null) : page.value),
  onBack: () => {
    if (!detail.value) return false
    close()
    return true
  },
})

// Lock page scroll under the dialog.
watch(detail, (d) => document.documentElement.classList.toggle('is-locked', d !== null))

// Focus starts on the first featured card, so the remote works straight away.
watch(view, (v, old) => {
  if (v && !old) nextTick(() => focusDefault(page.value))
})

onMounted(load)
</script>

<template>
  <div ref="page" class="page" data-nav-page :inert="detail !== null">
    <TopBar :chip-id="chipId" @chip="chipId = $event" @surprise="surprise" />

    <main>
      <p v-if="loading" class="status">Loading games…</p>
      <div v-else-if="error" class="status" data-nav-row>
        <p>{{ error }}</p>
        <button type="button" class="retry" data-nav-item data-nav-default @click="load">
          Try again
        </button>
      </div>
      <template v-else-if="view">
        <GameRow
          v-if="view.featured.length"
          id="featured"
          title="Start here"
          size="hero"
          :games="view.featured"
          is-default
          eager
          @open="open"
        />
        <GameRow
          v-for="(row, i) in view.shelves"
          :key="row.shelf.id"
          :id="row.shelf.id"
          :title="row.shelf.name"
          size="card"
          :games="row.games"
          :is-default="!view.featured.length && i === 0"
          :eager="i < 2"
          @open="open"
        />
        <p v-if="!view.all.length" class="status">No games fit that many players.</p>
      </template>
    </main>
  </div>

  <DetailPanel v-if="detail" ref="dialog" :game="detail" :shelf-name="shelfName" @close="close" />
</template>

<style scoped>
.page {
  padding-bottom: var(--safe-y);
}
main {
  margin-top: 1.5rem;
}
.status {
  padding: 2rem var(--safe-x);
  font-size: 1.5rem;
}
.retry {
  padding: 0.5rem 1.5rem;
  border-radius: 999px;
  border: 0;
  background: var(--orange);
  color: var(--on-accent);
  font-weight: 700;
}
</style>
