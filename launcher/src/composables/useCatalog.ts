import { shallowRef } from 'vue'
import { catalogUrl, loadCatalog, type CatalogV1 } from '../lib/catalog'

export function useCatalog() {
  const catalog = shallowRef<CatalogV1 | null>(null)
  const error = shallowRef<string | null>(null)
  const loading = shallowRef(false)

  async function load() {
    loading.value = true
    error.value = null
    try {
      catalog.value = await loadCatalog(catalogUrl(import.meta.env.BASE_URL))
    } catch (e) {
      error.value = e instanceof Error ? e.message : String(e)
    } finally {
      loading.value = false
    }
  }

  return { catalog, error, loading, load }
}
