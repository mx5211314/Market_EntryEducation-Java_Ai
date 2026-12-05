import { ref, onMounted, onBeforeUnmount } from 'vue'

export const useNarrowScreen = () => {
  const media = typeof window !== 'undefined' && window.matchMedia
    ? window.matchMedia('(max-width: 768px)') : null
  const isNarrow = ref(media?.matches ?? false)
  const update = event => { isNarrow.value = event.matches }
  onMounted(() => media?.addEventListener('change', update))
  onBeforeUnmount(() => media?.removeEventListener('change', update))
  return isNarrow
}
