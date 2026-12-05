<template>
  <section class="service-status" :class="tone" role="status" aria-label="模型服务状态" :aria-busy="loading">
    <span class="status-dot" aria-hidden="true"></span>
    <div class="status-copy">
      <strong>{{ title }}</strong>
      <p>{{ compactDescription }}</p>
      <details v-if="status?.mode === 'LOCAL_TEST' && !error && !loading" class="status-details">
        <summary>模式说明</summary>
        <p>{{ description }}</p>
      </details>
    </div>
    <button v-if="error && !loading" type="button" @click="loadStatus">重试</button>
  </section>
</template>

<script setup>
import { computed, ref, onMounted, onUnmounted } from 'vue'
import { getChatServiceStatus } from '@/api/frontend'

const status = ref(null)
const loading = ref(false)
const error = ref(false)
let active = true
const tone = computed(() => error.value || status.value?.mode === 'UNCONFIGURED' ? 'unavailable' : status.value?.mode === 'LOCAL_TEST' ? 'local-test' : 'neutral')
const title = computed(() => loading.value || (!status.value && !error.value) ? '正在确认模型模式…' : error.value ? '暂时无法确认模型模式' : status.value.title)
const description = computed(() => loading.value || (!status.value && !error.value) ? '请以确认后的状态判断当前回复来源。' : error.value
  ? '当前回复来源尚未确认，不能据此判断真实模型可用或剩余额度。' : status.value.description)
const compactDescription = computed(() => !error.value && !loading.value && status.value?.mode === 'LOCAL_TEST'
  ? '固定测试回复，不消耗百炼额度。' : description.value)
const loadStatus = async () => {
  if (loading.value) return
  loading.value = true
  error.value = false
  try {
    const response = await getChatServiceStatus()
    if (!['LOCAL_TEST', 'LIVE', 'UNCONFIGURED'].includes(response?.mode) || !response.title || !response.description)
      throw new Error('模型状态无效')
    if (active) status.value = response
  } catch {
    if (active) error.value = true
  } finally {
    if (active) loading.value = false
  }
}
onMounted(loadStatus)
onUnmounted(() => { active = false })
</script>

<style scoped>
.service-status { display: flex; align-items: flex-start; gap: 10px; padding: 8px 20px; flex-shrink: 0; border-bottom: 1px solid #e8edf3; color: #46566a; background: #f5f8fc; }
.local-test { color: #795015; background: #fff7e8; border-bottom-color: #f0dfba; }
.unavailable { color: #9c3f35; background: #fff2f0; border-bottom-color: #f3d4ce; }
.status-dot { width: 7px; height: 7px; margin-top: 6px; flex-shrink: 0; border-radius: 50%; background: currentColor; }
.status-copy { min-width: 0; display: flex; align-items: baseline; flex-wrap: wrap; gap: 2px 12px; }
strong { font-size: 12px; line-height: 1.6; }
p { margin: 0; font-size: 12px; line-height: 1.6; overflow-wrap: anywhere; }
.status-details { font-size: 12px; line-height: 1.6; }
.status-details summary { cursor: pointer; text-decoration: underline; text-underline-offset: 3px; padding: 2px 0; }
.status-details summary:focus-visible { outline: 2px solid #245f9e; outline-offset: 3px; }
.status-details[open] { flex-basis: 100%; }
.status-details[open] p { margin: 4px 0; }
button { margin-left: auto; min-height: 36px; padding: 0 10px; border: 1px solid currentColor; border-radius: 6px; background: transparent; color: inherit; flex-shrink: 0; cursor: pointer; }
button:focus-visible { outline: 2px solid #245f9e; outline-offset: 3px; }
@media (max-width: 768px) {
  .service-status { padding: 8px 12px; gap: 8px; }
  button { min-height: 44px; }
}
</style>
