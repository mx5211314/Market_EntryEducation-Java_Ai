<template>
  <section class="learning-path" aria-labelledby="learning-path-title" :aria-busy="loading">
    <div class="path-heading">
      <div><p class="path-eyebrow">从这里开始</p><h2 id="learning-path-title">给新手的三步阅读路线</h2></div>
      <span class="path-count">3 个主题</span>
    </div>
    <ol class="path-list">
      <li v-for="(step, index) in steps" :key="step.keyword">
        <router-link :to="destination(step)" class="path-link">
          <span class="step-number" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
          <div class="step-content">
            <span class="step-topic">{{ step.topic }}</span>
            <h3>{{ step.article?.title || step.title }}</h3>
            <p>{{ step.description }}</p>
            <span class="step-action">{{ step.article ? '阅读文章' : '浏览相关主题' }}<span v-if="step.article?.readFlag === true" class="read-mark"> · 已读</span></span>
          </div>
          <el-icon class="step-arrow" aria-hidden="true"><ArrowRight /></el-icon>
        </router-link>
      </li>
    </ol>
    <p v-if="loading" class="path-notice" role="status">正在查找入门文章，仍可按主题浏览。</p>
    <div v-else-if="hasError" class="path-notice" role="status">
      <span>部分文章暂未加载，仍可按主题浏览。</span><button type="button" @click="loadArticles">重试</button>
    </div>
    <p v-else class="path-notice">按顺序读，也可以选一个感兴趣的主题。{{ hasArticles ? '' : '文章发布后会在这里显示。' }}</p>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ArrowRight } from '@element-plus/icons-vue'
import { getKnowledgeList } from '@/api/frontend'

const emit = defineEmits(['start-change'])
const steps = ref([
  { topic: '认识投资品种', title: '先了解股票与基金', keyword: '股票', description: '从基础概念开始，认识不同的投资品种。', article: null },
  { topic: '理解常见风险', title: '收益之外，也要看风险', keyword: '风险', description: '了解波动与损失，建立自己的风险意识。', article: null },
  { topic: '了解交易规则', title: '做决定前，先读懂规则', keyword: '交易', description: '逐步了解交易方式、费用与投资者保护。', article: null }
])
const loading = ref(true)
const hasError = ref(false)
const hasArticles = computed(() => steps.value.some(step => step.article))
let requestId = 0

const destination = step => step.article
  ? '/knowledge/' + encodeURIComponent(step.article.id)
  : { path: '/knowledge', query: { keyword: step.keyword } }

// 只链接接口中真实存在的文章；优先基础标题，不把浏览量当作入门难度。
const chooseArticle = records => {
  const valid = Array.isArray(records) ? records.filter(article => article?.id != null && String(article.id).trim() && typeof article.title === 'string' && article.title.trim()) : []
  return valid.find(article => /基础|入门|新手|什么是|初识|须知/.test(article.title)) || valid[0] || null
}

const loadArticles = async () => {
  const currentRequest = ++requestId
  loading.value = true
  hasError.value = false
  await Promise.all(steps.value.map(async step => {
    try {
      const result = await getKnowledgeList({ pageNum: 1, pageSize: 5, keyword: step.keyword, sortField: 'publishedAt', sortDirection: 'desc' }, { silentError: true })
      if (currentRequest !== requestId) return
      step.article = chooseArticle(result?.records)
    } catch {
      if (currentRequest === requestId) hasError.value = true
    }
  }))
  if (currentRequest !== requestId) return
  loading.value = false
  emit('start-change', steps.value[0].article ? destination(steps.value[0]) : { path: '/knowledge', query: { guide: 'beginner' } })
}

onMounted(loadArticles)
onBeforeUnmount(() => { requestId++ })
</script>

<style scoped>
.learning-path { min-width: 0; border: 1px solid #dce5ed; border-radius: 16px; background: #fff; color: #243247; overflow: hidden; }
.path-heading { padding: 24px 26px 17px; display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; }
.path-eyebrow { font-size: 12px; font-weight: 600; color: #337ecc; margin-bottom: 8px; }
.path-heading h2 { font-size: 20px; line-height: 1.45; letter-spacing: -.4px; }
.path-count { font-size: 12px; color: #64748b; white-space: nowrap; padding-top: 27px; }
.path-list { margin: 0; padding: 0 26px; list-style: none; }
.path-list li + li { border-top: 1px solid #e8edf2; }
.path-link { display: flex; align-items: flex-start; gap: 16px; padding: 19px 0; color: inherit; border-radius: 4px; }
.path-link:hover h3 { color: #246bb2; }
.path-link:focus-visible { outline: 2px solid #337ecc; outline-offset: 4px; }
.step-number { font-size: 13px; font-weight: 600; color: #337ecc; padding-top: 2px; font-variant-numeric: tabular-nums; }
.step-content { flex: 1; min-width: 0; }
.step-topic { display: block; color: #64748b; font-size: 12px; margin-bottom: 5px; }
.step-content h3 { font-size: 16px; font-weight: 650; line-height: 1.55; overflow-wrap: anywhere; }
.step-content p { color: #64748b; font-size: 13px; line-height: 1.7; margin-top: 5px; }
.step-action { display: block; color: #246bb2; font-size: 12px; margin-top: 9px; }
.read-mark { color: #59705e; }
.step-arrow { flex-shrink: 0; color: #8093a7; margin-top: 24px; }
.path-notice { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; background: #f7f9fc; border-top: 1px solid #e8edf2; color: #64748b; font-size: 12px; line-height: 1.7; padding: 13px 26px; }
.path-notice button { border: 0; padding: 4px; min-height: 32px; background: transparent; color: #246bb2; text-decoration: underline; cursor: pointer; }
@media (max-width: 600px) {
  .path-heading { padding: 20px 20px 11px; }
  .path-heading h2 { font-size: 18px; }
  .path-count { display: none; }
  .path-list { padding: 0 20px; }
  .path-link { padding: 16px 0; gap: 12px; }
  .path-notice { padding: 12px 20px; }
}
</style>

