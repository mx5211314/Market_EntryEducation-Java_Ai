<template>
  <div class="home">
    <div class="home-inner">
      <section class="learning-hero" aria-labelledby="home-title">
        <div class="hero-copy">
          <p class="eyebrow">新手学习指南</p>
          <h1 id="home-title">先弄懂投资，<br /><span>再做自己的判断。</span></h1>
          <p class="hero-description">从基础概念开始，逐步了解风险与交易规则。<br class="desktop-break" />不用急着做决定，先把不懂的弄明白。</p>
          <div class="hero-actions">
            <router-link :to="startDestination" class="primary-action">开始入门学习 <el-icon aria-hidden="true"><ArrowRight /></el-icon></router-link>
            <router-link to="/knowledge" class="text-action">浏览全部知识</router-link>
          </div>
          <p class="access-note"><el-icon aria-hidden="true"><Reading /></el-icon> 知识库开放阅读，无需登录</p>
          <div v-if="isLoggedIn" class="personal-links" aria-label="个人学习入口">
            <router-link to="/assessment">风险测评 <b :class="{ 'status-warning': suitability.needsAssessment }">{{ riskStatus }}</b></router-link>
            <router-link to="/diary">投资日记 <b>{{ mineLoaded ? (mine.total ? mine.disciplineScore : '尚无记录') : personalLoading ? '加载中' : '暂不可用' }}</b></router-link>
            <router-link to="/diary" v-if="mine.pendingCount">待回顾 <b class="status-warning">{{ mine.pendingCount }} 条</b></router-link>
            <router-link to="/favorites">我的收藏 <el-icon aria-hidden="true"><ArrowRight /></el-icon></router-link>
          </div>
          <AsyncPageState v-if="isLoggedIn && personalLoading" compact class="personal-state" type="loading"
            title="正在加载个人学习进度" description="您可以继续浏览知识库。" />
          <AsyncPageState v-else-if="isLoggedIn && personalError" compact class="personal-state" type="error"
            title="学习进度暂时无法更新" :description="personalError" action-label="重新加载" @action="loadMine" />
          <router-link v-if="isLoggedIn && mineLoaded && !personalLoading && !personalError" :to="nextStep.path" class="personal-next">接下来：{{ nextStep.text }} <el-icon aria-hidden="true"><ArrowRight /></el-icon></router-link>
        </div>
        <LearningPath @start-change="startDestination = $event" />
      </section>

      <section class="explore-section" aria-labelledby="explore-title">
        <div class="section-heading">
          <div><h2 id="explore-title">也可以，从你的问题开始</h2><p>选择感兴趣的主题，在知识库里继续了解。</p></div>
          <router-link to="/knowledge" class="section-more">全部文章 <el-icon aria-hidden="true"><ArrowRight /></el-icon></router-link>
        </div>
        <div class="topic-links">
          <router-link v-for="topic in topics" :key="topic.keyword" :to="{ path: '/knowledge', query: { keyword: topic.keyword } }">
            <el-icon class="topic-icon" aria-hidden="true"><component :is="topic.icon" /></el-icon>
            <div><h3>{{ topic.title }}</h3><p>{{ topic.description }}</p></div>
            <el-icon class="topic-arrow" aria-hidden="true"><ArrowRight /></el-icon>
          </router-link>
        </div>
      </section>

      <section class="tools-section" aria-labelledby="tools-title">
        <div class="section-heading">
          <div><h2 id="tools-title">学习之外，需要时再用</h2><p>辅助理解、认识自己，或回看做过的决定。</p></div>
          <span v-if="!isLoggedIn" class="login-note">以下工具需登录</span>
        </div>
        <div class="tools-grid">
          <router-link to="/chat" class="tool-link">
            <el-icon class="tool-icon" aria-hidden="true"><ChatDotRound /></el-icon>
            <div><h3>智能问答 <el-icon aria-hidden="true"><ArrowRight /></el-icon></h3><p>有概念没看懂？让 AI 辅助解释，重要信息请核验。</p></div>
          </router-link>
          <router-link to="/assessment" class="tool-link">
            <el-icon class="tool-icon" aria-hidden="true"><DataAnalysis /></el-icon>
            <div><h3>风险测评 <el-icon aria-hidden="true"><ArrowRight /></el-icon></h3><p>通过自评了解自己对波动与损失的承受程度。</p></div>
          </router-link>
          <router-link to="/diary" class="tool-link">
            <el-icon class="tool-icon" aria-hidden="true"><EditPen /></el-icon>
            <div><h3>投资日记 <el-icon aria-hidden="true"><ArrowRight /></el-icon></h3><p>记录决定、理由与计划，之后回来复盘。</p></div>
          </router-link>
        </div>
      </section>
      <footer class="home-footer">内容与工具仅用于学习参考，不构成投资建议、产品推荐或收益承诺。</footer>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { ArrowRight, Reading, ChatDotRound, DataAnalysis, EditPen, Coin, Warning, Document, Lock } from '@element-plus/icons-vue'
import { getDiaryStats } from '@/api/frontend'
import { useSuitabilityStore } from '@/stores/suitability'
import LearningPath from '@/components/LearningPath.vue'
import AsyncPageState from '@/components/AsyncPageState.vue'

const suitability = useSuitabilityStore()
const isLoggedIn = ref(!!sessionStorage.getItem('token'))
const mine = ref({ disciplineScore: 0, pendingCount: 0, total: 0, weekTrades: 0 })
const mineLoaded = ref(false)
const personalLoading = ref(false)
const personalError = ref('')
const assessmentError = ref(false)
let personalRequest = 0
const riskStatus = computed(() => {
  if ((personalLoading.value || suitability.loading) && !suitability.exists) return '检查中'
  if (assessmentError.value && !suitability.exists) return '暂不可用'
  if (!suitability.exists) return '未测评'
  if (suitability.expired) return '已过期'
  return suitability.levelCode || '已完成'
})
const nextStep = computed(() => {
  if (suitability.needsAssessment) return { text: suitability.expired ? '更新已过期的风险测评' : '完成风险自评，了解自己的承受程度', path: '/assessment' }
  if (mine.value.pendingCount > 0) return { text: '回顾 ' + mine.value.pendingCount + ' 条投资日记', path: '/diary' }
  if (!mine.value.total) return { text: '从基础知识开始学习', path: '/knowledge' }
  if ((mine.value.disciplineScore || 0) < 60) return { text: '回顾交易计划与执行记录', path: '/diary' }
  return { text: '继续学习风险管理方法', path: '/knowledge' }
})
const startDestination = ref({ path: '/knowledge', query: { guide: 'beginner' } })
const loadMine = async () => {
  if (personalLoading.value) return
  isLoggedIn.value = !!sessionStorage.getItem('token')
  if (!isLoggedIn.value) return
  const requestId = ++personalRequest
  personalLoading.value = true
  const [assessmentResult, diaryResult] = await Promise.allSettled([suitability.load(), getDiaryStats()])
  if (requestId !== personalRequest) return
  assessmentError.value = assessmentResult.status === 'rejected'
  if (diaryResult.status === 'fulfilled' && diaryResult.value) {
    const result = diaryResult.value
    mine.value = {
      disciplineScore: result?.disciplineScore || 0,
      pendingCount: result?.pendingCount || 0,
      total: result?.total || 0,
      weekTrades: result?.weekTrades || 0
    }
    mineLoaded.value = true
  }
  const unavailable = [
    assessmentError.value ? '风险测评' : '',
    diaryResult.status === 'rejected' || !diaryResult.value ? '日记进度' : ''
  ].filter(Boolean)
  personalError.value = unavailable.length ? unavailable.join('、') + '暂时无法更新，请重试。已加载的信息仍保留。' : ''
  personalLoading.value = false
}
const topics = [
  { title: '基金是什么？', description: '了解基金的基础概念', keyword: '基金', icon: Coin },
  { title: '投资有哪些风险？', description: '认识波动与可能的损失', keyword: '风险', icon: Warning },
  { title: '交易前要懂什么？', description: '了解费用与交易规则', keyword: '交易', icon: Document },
  { title: '如何识别投资骗局？', description: '了解防范诈骗的知识', keyword: '诈骗', icon: Lock }
]
onMounted(loadMine)
onBeforeUnmount(() => { personalRequest++ })
</script>

<style scoped>
.home { min-height: calc(100dvh - 60px); background: var(--surface-page); color: var(--ink); }
.home-inner { max-width: var(--content-width); box-sizing: border-box; padding: 56px var(--page-gutter) 0; margin: 0 auto; }
.learning-hero { display: grid; grid-template-columns: 1fr 1.05fr; align-items: center; gap: 64px; }
.hero-copy { padding: 16px 0; min-width: 0; }
.eyebrow { display: flex; align-items: center; gap: 9px; font-size: 13px; color: #337ecc; font-weight: 600; letter-spacing: 1px; margin-bottom: 24px; }
.eyebrow::before { content: ''; width: 20px; height: 2px; background: #337ecc; }
.hero-copy h1 { font-size: clamp(30px, 3.3vw, 43px); font-weight: 750; letter-spacing: -1.2px; line-height: 1.4; }
.hero-copy h1 span { color: #246bb2; }
.hero-description { color: #64748b; font-size: 15px; line-height: 1.9; margin-top: 23px; }
.hero-actions { display: flex; align-items: center; gap: 22px; margin-top: 30px; flex-wrap: wrap; }
.primary-action { display: inline-flex; justify-content: center; align-items: center; gap: 22px; min-height: 48px; padding: 0 23px; border-radius: 8px; background: #337ecc; color: white; font-size: 15px; font-weight: 600; transition: background .15s; }
.primary-action:hover { background: #246bb2; }
.text-action, .section-more { display: inline-flex; align-items: center; gap: 8px; min-height: 44px; color: #46617a; font-size: 14px; }
.text-action:hover, .section-more:hover { color: #246bb2; text-decoration: underline; }
.access-note { display: flex; align-items: center; gap: 7px; font-size: 12px; color: #64748b; margin-top: 15px; }
.personal-links { display: flex; flex-wrap: wrap; gap: 7px 18px; border-top: 1px solid #dfe6ed; padding-top: 13px; margin-top: 22px; }
.personal-links a { display: inline-flex; align-items: center; gap: 5px; color: #46617a; font-size: 12px; min-height: 34px; }
.personal-links b { color: #243247; font-weight: 600; }
.personal-links .status-warning { color: #9a5b08; }
.personal-next { display: inline-flex; align-items: center; gap: 6px; color: #246bb2; font-size: 13px; line-height: 1.7; margin-top: 8px; padding: 6px 0; }
.personal-next:hover { text-decoration: underline; }
.personal-state { margin-top: 12px; }
.explore-section { padding: 44px 0 36px; }
.section-heading { display: flex; align-items: center; justify-content: space-between; gap: 20px; margin-bottom: 20px; }
.section-heading h2 { font-size: 20px; line-height: 1.5; letter-spacing: -.3px; }
.section-heading p { font-size: 13px; color: #64748b; margin-top: 6px; line-height: 1.7; }
.section-more { flex-shrink: 0; font-size: 13px; }
.topic-links { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 30px; border-top: 1px solid #dfe6ed; }
.topic-links > a { display: flex; align-items: center; gap: 14px; color: inherit; padding: 20px 0; border-bottom: 1px solid #dfe6ed; min-width: 0; }
.topic-links h3 { font-size: 15px; line-height: 1.6; font-weight: 600; }
.topic-links p { font-size: 13px; line-height: 1.6; color: #64748b; margin-top: 3px; }
.topic-icon { color: #337ecc; width: 38px; height: 38px; border-radius: 10px; background: #edf3fa; flex-shrink: 0; font-size: 20px; }
.topic-arrow { margin-left: auto; color: #8093a7; flex-shrink: 0; }
.topic-links > a:hover h3, .tool-link:hover h3 { color: #246bb2; }
.tools-section { border-top: 1px solid #dfe6ed; padding: 32px 0; }
.login-note { color: #64748b; font-size: 12px; flex-shrink: 0; }
.tools-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 28px; }
.tool-link { display: flex; align-items: flex-start; gap: 12px; color: inherit; padding: 6px 0; }
.tool-icon { color: #64748b; font-size: 21px; padding-top: 3px; flex-shrink: 0; }
.tool-link h3 { display: flex; align-items: center; gap: 8px; font-size: 15px; line-height: 1.7; }
.tool-link h3 .el-icon { font-size: 13px; color: #8093a7; }
.tool-link p { font-size: 13px; color: #64748b; line-height: 1.8; margin-top: 5px; }
.home-footer { padding: 20px 0 25px; border-top: 1px solid #dfe6ed; font-size: 12px; color: #64748b; line-height: 1.8; }
.home a:focus-visible { outline: 2px solid #337ecc; outline-offset: 5px; border-radius: 5px; }
@media (max-width: 1000px) {
  .home-inner { padding-top: 36px; }
  .learning-hero { gap: 30px; }
  .hero-actions { gap: 14px; }
  .desktop-break { display: none; }
}
@media (max-width: 760px) {
  .home-inner { padding: 28px 20px 0; }
  .learning-hero { grid-template-columns: minmax(0, 1fr); gap: 28px; }
  .hero-copy { padding: 0; }
  .eyebrow { margin-bottom: 14px; }
  .hero-copy h1 { font-size: 32px; letter-spacing: -.8px; }
  .hero-description { font-size: 14px; margin-top: 15px; }
  .hero-actions { margin-top: 21px; gap: 18px; }
  .primary-action { padding: 0 18px; gap: 12px; font-size: 14px; }
  .text-action { font-size: 13px; }
  .explore-section { padding: 30px 0 25px; }
  .section-heading { gap: 12px; align-items: flex-start; margin-bottom: 15px; }
  .section-heading h2 { font-size: 18px; }
  .section-heading p { font-size: 13px; }
  .section-more { min-height: 28px; font-size: 12px; }
  .topic-links { grid-template-columns: minmax(0, 1fr); }
  .topic-links > a { padding: 16px 0; }
  .tools-section { padding: 25px 0; }
  .tools-section .section-heading { flex-direction: column; gap: 5px; }
  .tools-grid { grid-template-columns: minmax(0, 1fr); gap: 18px; }
  .home-footer { padding-bottom: 22px; }
}
@media (prefers-reduced-motion: reduce) { .primary-action { transition: none; } }
</style>
