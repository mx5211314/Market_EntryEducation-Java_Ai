<template>
  <div ref="articleRoot" class="article-detail-container">
    <!-- 细头部：跟知识库列表页同一条白底导航条，不再用大渐变 banner -->
    <div class="page-head">
      <div class="head-inner">
        <button type="button" class="back-btn" @click="goBack">
          <el-icon><ArrowLeft /></el-icon>
          <span>返回</span>
        </button>
        <span class="head-sep">/</span>
        <router-link class="head-crumb" to="/knowledge">投资知识库</router-link>
        <span class="head-sep" v-if="article.category">/</span>
        <span class="head-current" v-if="article.category">{{ article.category }}</span>
        <span v-if="article.id" class="reading-time">约 {{ readingMinutes }} 分钟 · 阅读进度 {{ Math.round(readingProgress) }}%</span>
      </div>
      <div v-if="article.id && !loading" class="reading-progress" role="progressbar" aria-label="文章阅读进度" aria-valuemin="0" aria-valuemax="100" :aria-valuenow="Math.round(readingProgress)">
        <span :style="{ width: readingProgress + '%' }"></span>
      </div>
    </div>

    <AsyncPageState v-if="loading" type="loading" title="正在加载文章" description="文章正文和阅读信息即将显示。" />
    <AsyncPageState v-else-if="loadError" type="error" :title="loadError.title" :description="loadError.description"
      :action-label="loadError.retryable ? '重新加载' : ''" :secondary-label="loadError.needsLogin ? '去登录' : '返回知识库'"
      @action="loadArticle()" @secondary="loadError.needsLogin ? loginToRead() : router.push('/knowledge')" />
    <div class="content" v-else-if="article.id">
      <!-- 文章信息卡片 -->
      <div class="article-card">
        <div class="cover-banner" v-if="article.coverImage">
          <el-image :src="article.coverImage" fit="cover">
            <template #error>
              <div class="cover-fallback">封面加载失败</div>
            </template>
          </el-image>
        </div>
        <h1 class="article-title">{{ article.title }}</h1>
        <div class="article-header">
          <span class="publish-date">{{ formatDate(article.publishedAt || article.createdAt) }}</span>
          <span class="dot">·</span>
          <span>{{ article.author || '管理员' }}</span>
          <span class="dot">·</span>
          <span>{{ formatNumber(article.readCount || 0) }} 次阅读</span>
          <span class="dot">·</span>
          <span>约 {{ readingMinutes }} 分钟</span>
          <template v-if="article.updatedAt">
            <span class="dot">·</span>
            <span>更新于 {{ formatUpdateTime(article.updatedAt) }}</span>
          </template>
        </div>

        <!-- 摘要 -->
        <div class="article-summary" v-if="article.summary">
          <el-icon><InfoFilled /></el-icon>
          <p>{{ article.summary }}</p>
        </div>
      </div>

      <!-- 正文内容 -->
      <div ref="articleBody" class="article-card content-card">
        <!-- 后台用 wangEditor 存的是 HTML，SQL 里灌的种子文章是 Markdown，两种都要能渲染 -->
        <div v-if="isHtmlContent" class="content-wrapper" v-html="safeContent"></div>
        <MarkdownRenderer v-else class="content-wrapper" :content="article.content" />
      </div>

      <!-- 标签区域 -->
      <div class="article-card tags-card" v-if="article.tagArray && article.tagArray.length">
        <div class="tags-title">
          <el-icon><PriceTag /></el-icon>
          相关标签
        </div>
        <div class="tags-list">
          <el-tag
            v-for="tag in article.tagArray"
            :key="tag"
            size="large"
            effect="light"
            class="tag-item">
            {{ tag }}
          </el-tag>
        </div>
      </div>

      <!-- 操作按钮 -->
      <div class="action-buttons">
        <el-button type="primary" :loading="favoriteBusy" @click="toggleFavorite">
          <el-icon><Star :class="{ filled: favorited }" /></el-icon>
          {{ favorited ? '取消收藏' : '收藏文章' }}
        </el-button>
        <el-button @click="router.push('/knowledge')">
          <el-icon><List /></el-icon>
          返回列表
        </el-button>
        <el-button @click="handleShare">
          <el-icon><Share /></el-icon>
          分享文章
        </el-button>
      </div>

      <!-- 推荐阅读 -->
      <div class="recommend-section" v-if="recommendList.length">
        <div class="section-title">
          <el-icon><TrendCharts /></el-icon>
          相关推荐
        </div>
        <div class="recommend-grid">
          <router-link
            v-for="item in recommendList"
            :key="item.id"
            class="recommend-card"
            :to="'/knowledge/' + item.id">
            <div class="rec-cover" v-if="item.coverImage">
              <el-image :src="item.coverImage" fit="cover" lazy />
            </div>
            <div class="rec-info">
              <h4>{{ item.title }}</h4>
              <div class="rec-meta">
                <el-tag size="small" effect="plain">{{ item.category }}</el-tag>
                <span class="read-count">
                  <el-icon><View /></el-icon>
                  {{ item.readCount || 0 }}
                </span>
              </div>
            </div>
          </router-link>
        </div>
      </div>
    </div>

  </div>
</template>

<script setup>
import { ref, computed, watch, onBeforeUnmount, onMounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  getKnowledgeDetail, getRecommendList,
  checkFavorite, addFavorite, removeFavorite
} from '@/api/frontend';
import DOMPurify from 'dompurify'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
import AsyncPageState from '@/components/AsyncPageState.vue'
import {
  ArrowLeft, View, Star, List, Share,
  InfoFilled, PriceTag, TrendCharts
} from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()

const article = ref({})
const favorited = ref(false)
const recommendList = ref([])
const loading = ref(true)
const loadError = ref(null)
const favoriteBusy = ref(false)
const articleRoot = ref(null)
const articleBody = ref(null)
const readingProgress = ref(0)
let readingScrollContainer = null
let readingResizeObserver = null
const readingMinutes = computed(() => {
  const plainText = String(article.value.content || '').replace(/<[^>]*>/g, ' ').replace(/[#*_>{}\[\]()-]/g, ' ').trim()
  return Math.max(1, Math.ceil(plainText.length / 450))
})
const updateReadingProgress = () => {
  if (!articleBody.value || loading.value || loadError.value) { readingProgress.value = 0; return }
  const container = readingScrollContainer === window ? null : readingScrollContainer
  const viewportTop = container?.getBoundingClientRect().top || 0
  const viewportHeight = container?.clientHeight || window.innerHeight
  const headerHeight = articleRoot.value?.querySelector('.page-head')?.offsetHeight || 0
  const body = articleBody.value.getBoundingClientRect()
  const range = body.height - Math.max(1, viewportHeight - headerHeight)
  const progress = range > 0 ? (viewportTop + headerHeight - body.top) / range * 100
    : body.bottom <= viewportTop + viewportHeight ? 100 : 0
  readingProgress.value = Math.max(0, Math.min(100, progress))
}
let articleRequest = 0
const isCurrentArticle = requestId => requestId === articleRequest
const goBack = () => {
  if (window.history.state?.back) router.back()
  else router.push('/knowledge')
}

const loginToRead = () => {
  if (loadError.value?.needsLogin) {
    for (const key of ['token', 'username', 'nickname', 'role', 'userInfo']) sessionStorage.removeItem(key)
  }
  sessionStorage.setItem('redirect', route.fullPath)
  router.push('/auth/login')
}

const isHtmlContent = computed(() => /<(p|div|h[1-6]|ul|ol|img|blockquote|pre)[\s>]/i.test(article.value.content || ''))

// 正文是后台富文本编辑器存的原始 HTML，必须过一遍消毒再进 v-html，否则文章内容就是 XSS 入口。
// 不禁用 style：wangEditor 的排版靠内联样式，DOMPurify 本身会清掉里面的危险声明
const safeContent = computed(() => DOMPurify.sanitize(article.value.content || '', {
  ADD_ATTR: ['target'],
  FORBID_TAGS: ['form', 'input', 'button']
}))

// 跳转文章详情
const goToArticle = (id) => {
  router.push(`/knowledge/${id}`)
}

// 切换收藏
const toggleFavorite = async () => {
  if (favoriteBusy.value || !article.value.id) return
  const requestId = articleRequest
  const articleId = article.value.id
  if (!sessionStorage.getItem('token')) {
    loginToRead()
    return
  }
  favoriteBusy.value = true
  try {
    if (favorited.value) {
      await removeFavorite(articleId)
      if (!isCurrentArticle(requestId)) return
      favorited.value = false
      ElMessage.success('已取消收藏')
    } else {
      await addFavorite(articleId)
      if (!isCurrentArticle(requestId)) return
      favorited.value = true
      ElMessage.success('收藏成功')
    }
  } catch (e) {
    // 拦截器已提示后端返回的原因
  } finally {
    if (isCurrentArticle(requestId)) favoriteBusy.value = false
  }
}

const loadArticle = async (articleId = route.params.id) => {
  const requestId = ++articleRequest
  loading.value = true
  loadError.value = null
  article.value = {}
  favorited.value = false
  favoriteBusy.value = false
  recommendList.value = []
  try {
    const res = await getKnowledgeDetail(articleId, { silentError: true })
    if (!isCurrentArticle(requestId)) return
    if (!res?.id) throw { response: { status: 404 } }
    article.value = res
  } catch (e) {
    if (!isCurrentArticle(requestId)) return
    const status = e.response?.status
    const needsLogin = status === 401 || (status === 403 && !sessionStorage.getItem('token'))
    const missing = status === 404 || status === 410
    loadError.value = {
      needsLogin,
      retryable: !missing,
      title: needsLogin ? '当前文章需要登录后查看' : missing ? '文章不存在或已下架' : status === 403 ? '暂时无法访问这篇文章' : '文章加载失败',
      description: needsLogin ? '登录后将返回这篇文章继续阅读。' : missing ? '可以返回知识库，阅读其他文章。' : status === 403 ? '当前账号没有访问权限，可重新加载或联系管理员。' : '请检查网络连接，然后重新加载。'
    }
    return
  } finally {
    if (isCurrentArticle(requestId)) loading.value = false
  }
  if (!isCurrentArticle(requestId)) return
  await Promise.all([loadFavorite(articleId, requestId), loadRecommend(article.value.category, articleId, requestId)])
}

const loadFavorite = async (articleId, requestId) => {
  if (!sessionStorage.getItem('token')) return
  favoriteBusy.value = true
  try {
    const res = await checkFavorite(articleId, { silentError: true })
    if (isCurrentArticle(requestId)) favorited.value = res?.favorited === true
  } catch (e) {
    // 收藏状态加载失败不影响正文阅读。
  } finally {
    if (isCurrentArticle(requestId)) favoriteBusy.value = false
  }
}

// 加载相关文章
const loadRecommend = async (category, articleId, requestId) => {
  try {
    const params = {
      pageNum: 1,
      pageSize: 4,
      category,
      sortField: 'readCount',
      sortDirection: 'desc'
    };
    const res = await getRecommendList(params, { silentError: true })
    if (isCurrentArticle(requestId)) recommendList.value = (res?.records || []).filter(a => String(a.id) !== String(articleId))
  } catch (e) {
    console.error('加载推荐失败:', e);
  }
}

// 等路由提交后再读取新 ID，前进、后退与相关推荐共用同一加载入口。
watch(() => route.params.id, id => { loadArticle(id) }, { immediate: true })
watch([article, loading], async () => {
  await nextTick()
  readingResizeObserver?.disconnect()
  if (articleBody.value) readingResizeObserver?.observe(articleBody.value)
  updateReadingProgress()
}, { flush: 'post' })
onMounted(() => {
  readingScrollContainer = articleRoot.value?.closest('.el-main') || window
  readingScrollContainer.addEventListener('scroll', updateReadingProgress, { passive: true })
  articleRoot.value?.addEventListener('load', updateReadingProgress, true)
  window.addEventListener('resize', updateReadingProgress, { passive: true })
  if (typeof ResizeObserver !== 'undefined') {
    readingResizeObserver = new ResizeObserver(updateReadingProgress)
    if (articleBody.value) readingResizeObserver.observe(articleBody.value)
  }
  updateReadingProgress()
})
onBeforeUnmount(() => {
  articleRequest++
  readingScrollContainer?.removeEventListener('scroll', updateReadingProgress)
  articleRoot.value?.removeEventListener('load', updateReadingProgress, true)
  window.removeEventListener('resize', updateReadingProgress)
  readingResizeObserver?.disconnect()
})

// 分享文章
const handleShare = () => {
  const url = window.location.href
  navigator.clipboard.writeText(url).then(() => {
    ElMessage.success('链接已复制到剪贴板')
  }).catch(() => {
    ElMessage.error('复制失败，请手动复制链接')
  })
}

// 格式化日期
const formatDate = (date) => {
  if (!date) return ''
  const d = new Date(date)
  return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日`
}

// 格式化更新时间
const formatUpdateTime = (date) => {
  if (!date) return ''
  const d = new Date(date)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

// 格式化数字
const formatNumber = (num) => {
  if (num >= 10000) return (num / 10000).toFixed(1) + '万'
  return num
}

</script>

<style scoped lang="scss">
/* 配色与首页、知识库列表页统一 */
$brand: #337ecc;
$green: #67c23a;
$orange: #e6a23c;
$line: #dfe6ed;

.article-detail-container {
  position: relative;
  min-height: calc(100vh - 60px);
  background: var(--surface-page);
  padding-bottom: 56px;

}
/* 面包屑式细头部 */
.article-detail-container .page-head {
  position: sticky;
  top: 0;
  z-index: 5;
  border-bottom: 1px solid $line;
  background: rgba(255, 255, 255, 0.85);
  backdrop-filter: blur(12px);
  margin-bottom: 28px;

  .head-inner {
    max-width: 860px;
    margin: 0 auto;
    padding: 14px 24px;
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
    font-size: 13px;
    color: #999;
  }

  .back-btn {
    padding: 0;
    border: 0;
    background: transparent;
    font: inherit;
    min-height: 44px;
    display: inline-flex;
    align-items: center;
    gap: 5px;
    color: $brand;
    cursor: pointer;

    &:hover {
      opacity: 0.75;
    }
  }

  .head-crumb {
    min-height: 44px;
    display: inline-flex;
    align-items: center;
    color: #666;
    cursor: pointer;

    &:hover {
      color: $brand;
    }
  }

  .head-current {
    color: #333;
  }

  .head-sep {
    color: #ddd;
  }
}
.article-detail-container .reading-progress { position: absolute; inset: auto 0 0; height: 2px; overflow: hidden; }
.article-detail-container .reading-progress span { display: block; height: 100%; background: $brand; transition: width 0.12s linear; }
.reading-time { margin-left: auto; color: var(--ink-muted); font-size: 12px; line-height: 1.7; white-space: nowrap; }
/* 正文宽度收到 860，中文长行更好读 */
.article-detail-container .content {
  position: relative;
  z-index: 1;
  max-width: 860px;
  margin: 0 auto;
  padding: 0 24px;

  .article-card {
    background: #fff;
    border: 1px solid var(--surface-border);
    border-radius: 16px;
    padding: 36px 48px;
    margin-bottom: 20px;
  }

  /* 16:9 撑满正文宽度，服务端已经把封面统一裁成这个比例，这里不会再二次裁剪 */
  .cover-banner {
    aspect-ratio: 16 / 9;
    border-radius: 14px;
    overflow: hidden;
    margin-bottom: 22px;
    background: rgba(64, 158, 255, 0.06);

    :deep(.el-image) {
      width: 100%;
      height: 100%;
    }

    .cover-fallback {
      width: 100%;
      height: 100%;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 13px;
      color: #bbb;
    }
  }

  .article-title {
    font-size: 30px;
    font-weight: 800;
    color: #333;
    margin: 0 0 14px;
    line-height: 1.45;
    letter-spacing: .01em;
  }

  /* 作者、日期、阅读数串成一行灰字，不再各占一个图标块 */
  .article-header {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    font-size: 13px;
    color: #999;

    .dot {
      color: #ddd;
    }
  }
}
.article-detail-container .content {
  .article-summary {
    background: rgba(103, 194, 58, 0.06);
    border-left: 3px solid $green;
    border-radius: 0 12px 12px 0;
    padding: 14px 18px;
    margin: 20px 0 0;
    display: flex;
    gap: 12px;
    align-items: flex-start;

    .el-icon {
      color: $green;
      font-size: 17px;
      margin-top: 3px;
      flex-shrink: 0;
    }

    p {
      margin: 0;
      font-size: 14px;
      color: #666;
      line-height: 1.8;
    }
  }

  .tags-card {
    display: flex;
    align-items: center;
    gap: 14px;

    .tags-title {
      font-size: 13px;
      font-weight: 600;
      color: #999;
      display: flex;
      align-items: center;
      gap: 6px;
      flex-shrink: 0;
    }

    .tags-list {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }
  }
}
.article-detail-container .content-card {
  padding: 32px 0;

  .content-wrapper {
    max-width: 720px;
    margin: 0 auto;
    padding: 0 24px;
    font-size: 17px;
    color: #344256;
    line-height: 1.95;
    overflow-wrap: anywhere;

    :deep(h1) {
      font-size: 26px;
      font-weight: 800;
      color: #333;
      margin: 32px 0 16px;
      line-height: 1.4;
    }

    :deep(h2) {
      font-size: 22px;
      font-weight: 700;
      color: #333;
      margin: 28px 0 14px;
      padding-left: 12px;
      border-left: 3px solid $brand;
    }

    :deep(h3) {
      font-size: 18px;
      font-weight: 700;
      color: #333;
      margin: 24px 0 12px;
    }

    :deep(p) {
      margin: 0 0 1.3em;
    }

    :deep(strong) {
      font-weight: 700;
      color: #333;
    }

    :deep(img) {
      max-width: 100%;
      border-radius: 12px;
      margin: 12px 0;
    }
  }
}
.article-detail-container .content-card .content-wrapper {
  :deep(blockquote) {
    border-left: 3px solid $brand;
    background: rgba(64, 158, 255, 0.05);
    padding: 14px 18px;
    margin: 20px 0;
    border-radius: 0 12px 12px 0;
    color: #666;
  }

  :deep(pre) {
    background: #2b303b;
    color: #e6e9ef;
    padding: 16px;
    border-radius: 12px;
    overflow-x: auto;
    margin: 20px 0;
    font-size: 13px;
    line-height: 1.7;
  }

  :deep(code) {
    font-family: 'Courier New', monospace;
    font-size: 0.9em;
  }

  :deep(.inline-code) {
    background: rgba(64, 158, 255, 0.1);
    padding: 2px 7px;
    border-radius: 5px;
    color: $brand;
  }

  :deep(ul),
  :deep(ol) {
    padding-left: 26px;
    margin: 0 0 18px;

    li {
      margin-bottom: 8px;
      line-height: 1.85;
    }
  }

  :deep(a) {
    color: $brand;
    text-decoration: none;

    &:hover {
      text-decoration: underline;
    }
  }
  :deep(ul > li) { list-style: disc; }
  :deep(ol > li) { list-style: decimal; }
  :deep(table) { display: block; max-width: 100%; overflow-x: auto; }
}
.article-detail-container .content {
  .action-buttons {
    display: flex;
    gap: 12px;
    margin-top: 4px;
    flex-wrap: wrap;

    .el-button {
      margin-left: 0;
      min-height: 44px;
      display: flex;
      align-items: center;
      gap: 6px;
      border-radius: 12px;
      padding: 12px 22px;
    }
  }

  .recommend-section {
    margin-top: 36px;

    .section-title {
      font-size: 16px;
      font-weight: 700;
      color: #333;
      margin-bottom: 16px;
      display: flex;
      align-items: center;
      gap: 8px;

      .el-icon {
        color: $orange;
      }
    }

    .recommend-grid {
      display: grid;
      grid-template-columns: repeat(2, 1fr);
      gap: 16px;
    }
  }
}
.article-detail-container .recommend-card {
  background: #fff;
  border: 1px solid var(--surface-border);
  border-radius: 14px;
  overflow: hidden;
  cursor: pointer;
  transition: border-color 0.2s ease;
  display: flex;
  flex-direction: column;

  &:hover {
    border-color: $brand;

    h4 {
      color: $brand;
    }
  }

  .rec-cover {
    aspect-ratio: 16 / 9;
    background: rgba(64, 158, 255, 0.06);

    :deep(.el-image) {
      width: 100%;
      height: 100%;
    }
  }

  .rec-info {
    flex: 1;
    padding: 14px 16px;

    h4 {
      font-size: 14px;
      font-weight: 700;
      color: #333;
      margin: 0 0 10px;
      line-height: 1.5;
      transition: color 0.25s ease;
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }

    .rec-meta {
      display: flex;
      justify-content: space-between;
      align-items: center;

      .read-count {
        font-size: 12px;
        color: #999;
        display: flex;
        align-items: center;
        gap: 4px;
      }
    }
  }
}
.article-detail-container .loading-state {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 100px 20px;
  color: #999;

  .is-loading {
    animation: rotating 1.4s linear infinite;
    color: $brand;
    margin-bottom: 14px;
  }
}
.error-state {
  text-align: center;
  h2 { margin-bottom: 12px; color: #303133; font-size: 22px; }
  p { color: #606266; line-height: 1.8; }
  .state-actions { display: flex; flex-wrap: wrap; justify-content: center; gap: 12px; margin-top: 24px; }
  .state-actions .el-button { margin-left: 0; }
}
.back-btn:focus-visible, .head-crumb:focus-visible, .recommend-card:focus-visible { outline: 2px solid var(--primary-hover); outline-offset: 3px; }

@keyframes rotating {
  to { transform: rotate(360deg); }
}

@media (max-width: 768px) {
  .article-detail-container {
    .page-head .head-inner {
      padding: 12px 16px;
    }

    .content {
      padding: 0 16px;

      .content-card { padding: 24px 0; }

      .article-card {
        padding: 20px;
      }

      .article-card.content-card { padding: 20px 0; }

      .article-title {
        font-size: 23px;
      }

      .recommend-grid {
        grid-template-columns: 1fr;
      }

      .action-buttons .el-button {
        flex: 1;
        justify-content: center;
      }
    }

    .content-card {
      padding: 20px;

      .content-wrapper {
        font-size: 16px;
        line-height: 1.85;
        padding: 0 20px;

        :deep(h1) { font-size: 21px; }
        :deep(h2) { font-size: 19px; }
        :deep(h3) { font-size: 17px; }
      }
    }
  }
}
@media (prefers-reduced-motion: reduce) {
  .article-detail-container .reading-progress span { transition: none; }
}
</style>
