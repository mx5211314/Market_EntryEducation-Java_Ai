import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getAssessmentLatest } from '@/api/frontend'

export const useSuitabilityStore = defineStore('suitability', () => {
  const assessment = ref(null)
  const loading = ref(false)
  let pendingLoad = null

  const exists = computed(() => assessment.value?.exists === true)
  const expired = computed(() => {
    if (!exists.value) return false
    if (assessment.value.expired === true) return true
    const expiresAt = assessment.value.expiresAt
    return Boolean(expiresAt && new Date(expiresAt).getTime() < Date.now())
  })
  const needsAssessment = computed(() => !exists.value || expired.value)
  const level = computed(() => assessment.value?.level || '')
  const levelCode = computed(() => assessment.value?.levelCode || '')

  const reset = () => {
    assessment.value = null
    pendingLoad = null
    loading.value = false
  }

  const load = (force = false) => {
    if (!sessionStorage.getItem('token')) {
      reset()
      return Promise.resolve(null)
    }
    if (pendingLoad && !force) return pendingLoad

    loading.value = true
    const request = getAssessmentLatest()
      .then((result) => {
        assessment.value = result?.exists ? result : null
        return assessment.value
      })
      .catch((error) => {
        // 保留已有画像，网络暂时失败时不把已完成测评误判为未测评。
        if (!assessment.value) assessment.value = null
        throw error
      })
      .finally(() => {
        if (pendingLoad === request) {
          pendingLoad = null
          loading.value = false
        }
      })

    pendingLoad = request
    return request
  }

  return { assessment, loading, exists, expired, needsAssessment, level, levelCode, load, reset }
})
