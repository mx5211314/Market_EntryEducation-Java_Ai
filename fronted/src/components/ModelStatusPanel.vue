<template>
  <section class="model-panel" aria-labelledby="model-panel-title" :aria-busy="loading">
    <div class="panel-heading">
      <div>
        <h3 id="model-panel-title">模型服务与用量</h3>
        <p>查看当前回复来源、调用结果与本次运行用量</p>
      </div>
      <button type="button" class="refresh-button" :disabled="loading" @click="loadStatus">{{ loading ? '正在刷新…' : '刷新模型状态' }}</button>
    </div>
    <div v-if="error" class="load-error" role="alert">
      {{ status ? '刷新失败，以下保留上次数据。' : '模型状态加载失败，请重试。' }}
      <button type="button" :disabled="loading" @click="loadStatus">重试</button>
    </div>
    <p v-if="loading && !status" class="loading-text" role="status">正在读取模型状态…</p>
    <template v-if="status">
      <div class="mode-notice" :class="{ 'local-test': localTest }">
        <strong>{{ status.title }}</strong>
        <span>{{ localTest ? '固定测试回复，不消耗百炼额度。' : status.description }}</span>
      </div>
      <div class="model-grid">
        <article v-for="model in status.models" :key="model.kind" class="model-card">
          <div class="model-heading">
            <h4>{{ model.kind === 'CHAT' ? '聊天模型' : '向量模型' }}</h4>
            <span class="state-badge" :class="model.state?.toLowerCase()">{{ states[model.state] || '状态未知' }}</span>
          </div>
          <p class="model-name">{{ model.name || '尚未配置模型名称' }}</p>
          <dl class="model-metrics">
            <div><dt>{{ localTest ? '测试调用' : '应用调用' }}</dt><dd>{{ number(model.calls) }} 次</dd></div>
            <div><dt>成功 / 失败</dt><dd>{{ number(model.succeeded) }} / {{ number(model.failed) }}</dd></div>
            <div><dt>执行中</dt><dd>{{ number(model.inFlight) }} 次</dd></div>
          </dl>
          <div v-if="model.lastFailure" class="failure-note">
            <b>最近失败 · {{ time(model.lastFailureAt) }}</b>
            <span>{{ model.lastFailure.message }}</span>
          </div>
        </article>
      </div>
      <details class="usage-details">
        <summary>Token、额度与统计说明<span class="when-closed">展开</span><span class="when-open">收起</span></summary>
        <div class="usage-details-body">
          <p v-if="localTest" class="scope-note">{{ status.description }}</p>
          <div class="model-grid">
            <article v-for="model in status.models" :key="model.kind" class="model-detail">
              <h4>{{ model.kind === 'CHAT' ? '聊天模型' : '向量模型' }}明细</h4>
              <p class="provider">{{ model.provider }}</p>
              <dl class="detail-metrics">
                <div><dt>输入 Token</dt><dd>{{ tokens(model.inputTokens) }}</dd></div>
                <div><dt>输出 Token</dt><dd>{{ tokens(model.outputTokens) }}</dd></div>
                <div><dt>已报告总 Token</dt><dd>{{ tokens(model.totalTokens) }}</dd></div>
                <div><dt>平均耗时</dt><dd>{{ model.averageLatencyMs == null ? '暂无记录' : number(model.averageLatencyMs) + ' ms' }}</dd></div>
                <div><dt>最近成功</dt><dd>{{ time(model.lastSuccessAt) }}</dd></div>
              </dl>
              <p class="token-note">{{ tokenNote(model) }}</p>
            </article>
          </div>
          <div class="quota-row">
            <div><span>剩余免费 Token</span><strong>{{ remainingTokens }}</strong></div>
            <div><span>账户余额</span><strong>{{ remainingBalance }}</strong></div>
            <p>{{ status.quota.message }}</p>
          </div>
          <p class="scope-note">{{ status.scope }} Token 取模型响应值，未返回时显示“未提供”；这里的调用量不等于账户账单。</p>
          <p class="scope-note">统计开始：{{ time(status.startedAt) }} · 数据更新：{{ time(status.updatedAt) }}。刷新只读取统计，不调用模型。</p>
        </div>
      </details>
    </template>
  </section>
</template>

<script setup>
import { computed, ref, onMounted, onUnmounted } from 'vue'
import { getModelStatus } from '@/api/admin'

const status = ref(null)
const loading = ref(false)
const error = ref(false)
let active = true
const states = { LOCAL_TEST: '本地测试', UNCONFIGURED: '配置未完成', UNCHECKED: '尚未验证', HEALTHY: '最近调用成功', FAILED: '最近调用失败' }
const number = value => Number(value || 0).toLocaleString('zh-CN')
const time = value => value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '暂无记录'
const localTest = computed(() => status.value?.mode === 'LOCAL_TEST')
const tokens = value => localTest.value ? '不消耗真实额度' : value == null ? '未提供' : number(value)
const remainingTokens = computed(() => status.value?.quota?.remainingTokens == null ? '尚未查询' : number(status.value.quota.remainingTokens))
const remainingBalance = computed(() => status.value?.quota?.balance == null ? '尚未查询' : String(status.value.quota.balance))
const tokenNote = model => localTest.value ? '此处仅统计本地替身调用，不计入百炼账单。' : model.succeeded === 0
  ? '暂无成功调用，不能据此判断模型额度。'
  : `${number(model.tokenReports)} 次返回 Token 用量；${number(model.missingTokenReports)} 次未提供总 Token。失败请求可能产生的费用请核对服务商账单。`
const loadStatus = async () => {
  if (loading.value) return
  loading.value = true
  error.value = false
  try {
    const response = await getModelStatus()
    if (!['LOCAL_TEST', 'LIVE', 'UNCONFIGURED'].includes(response?.mode) || !Array.isArray(response.models) || !response.quota)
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
.model-panel { margin-bottom: 16px; padding: 16px 20px; border: 1px solid #dfe6ed; border-radius: 12px; background: #fff; }
.panel-heading, .model-heading { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
h3 { margin: 0; font-size: 16px; color: #1f2937; }
.panel-heading p, .scope-note { color: #677487; font-size: 12px; line-height: 1.7; margin: 5px 0 0; }
button { cursor: pointer; border: 1px solid #c6d4e4; border-radius: 7px; background: #fff; color: #245f9e; min-height: 36px; padding: 6px 12px; font: inherit; font-size: 12px; }
button:disabled { cursor: default; opacity: .65; }
button:focus-visible { outline: 2px solid #245f9e; outline-offset: 3px; }
.mode-notice { margin: 12px 0; padding: 8px 12px; display: flex; flex-wrap: wrap; gap: 4px 12px; border-radius: 8px; background: #f2f6fc; color: #3f5571; font-size: 12px; line-height: 1.7; }
.mode-notice.local-test { background: #fff6e6; color: #795015; }
.model-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.model-card { padding: 12px; border: 1px solid #e5ebf2; border-radius: 8px; min-width: 0; }
h4 { margin: 0; font-size: 13px; color: #46566a; }
.state-badge { padding: 3px 8px; background: #f1f4f8; border-radius: 20px; color: #526273; font-size: 11px; }
.state-badge.local_test { background: #fff0d2; color: #795015; }
.state-badge.healthy { background: #eaf5ee; color: #326b43; }
.state-badge.failed, .state-badge.unconfigured { background: #fff0ed; color: #a33f33; }
.model-name { margin: 8px 0; font-size: 14px; font-weight: 600; color: #1f2937; overflow-wrap: anywhere; }
.provider { color: #677487; font-size: 12px; margin: 0; }
.model-metrics { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; margin: 12px 0 0; }
.usage-details { margin-top: 12px; border-top: 1px solid #e5ebf2; }
.usage-details summary { min-height: 44px; display: flex; align-items: center; gap: 12px; color: #46566a; font-size: 12px; cursor: pointer; list-style: none; }
.usage-details summary::-webkit-details-marker { display: none; }
.usage-details summary span { margin-left: auto; color: #245f9e; }
.usage-details .when-open, .usage-details[open] .when-closed { display: none; }
.usage-details[open] .when-open { display: inline; }
.usage-details summary:focus-visible { outline: 2px solid #245f9e; outline-offset: 2px; border-radius: 4px; }
.usage-details-body > .scope-note:first-child { margin-bottom: 14px; }
.model-detail { min-width: 0; padding: 12px; background: #f8fafc; border-radius: 8px; }
.model-detail .provider { margin-top: 5px; }
.detail-metrics { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px 12px; margin: 14px 0; }
dt { font-size: 12px; color: #677487; margin-bottom: 5px; }
dd { margin: 0; font-size: 13px; color: #28394e; font-weight: 600; overflow-wrap: anywhere; }
.token-note { margin: 0; color: #677487; font-size: 12px; line-height: 1.7; }
.failure-note { display: flex; flex-direction: column; gap: 4px; background: #fff3f0; color: #9c3f35; padding: 10px; border-radius: 6px; margin-top: 12px; font-size: 12px; line-height: 1.7; }
.quota-row { display: flex; align-items: center; gap: 20px; flex-wrap: wrap; margin: 16px 0 10px; padding: 14px 16px; background: #f8fafc; border-radius: 8px; }
.quota-row div { display: flex; flex-direction: column; gap: 5px; }
.quota-row span, .quota-row p { color: #677487; font-size: 12px; line-height: 1.7; margin: 0; }
.quota-row strong { font-size: 14px; color: #3f5065; }
.quota-row p { flex: 1; min-width: 180px; }
.load-error { margin: 14px 0 0; color: #9c3f35; font-size: 13px; display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.loading-text { color: #677487; font-size: 13px; margin: 20px 0 0; }
@media (max-width: 768px) { .model-panel { padding: 14px; } .model-grid { grid-template-columns: minmax(0, 1fr); } .quota-row { gap: 14px; } }
</style>
