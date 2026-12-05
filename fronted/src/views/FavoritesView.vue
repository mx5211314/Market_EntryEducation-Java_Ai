<template>
  <div class="favorites-page">
    <div class="page-head">
      <div class="head-left">
        <h2>我的收藏</h2>
        <span class="head-note" v-if="total">共 {{ total }} 篇</span>
      </div>
      <el-button text bg @click="router.push('/knowledge')">去知识库找文章</el-button>
    </div>

    <AsyncPageState v-if="loadError" :compact="!!favorites.length" type="error" :title="loadError.needsLogin ? '登录状态已失效' : '收藏加载失败'"
      :description="loadError.needsLogin ? '登录后即可继续查看收藏文章。' : favorites.length ? '已保留上次加载的收藏，请重新加载后再试。' : '请检查网络连接，然后重新加载。'"
      action-label="重新加载" :secondary-label="loadError.needsLogin ? '去登录' : ''" :loading="loading"
      @action="loadFavorites(requestedPage)" @secondary="loginToRead" />
    <AsyncPageState v-if="loading && !favorites.length" type="loading" title="正在加载收藏" description="收藏的文章马上就会显示。" />
    <div v-if="favorites.length" class="fav-list" v-loading="loading" :aria-busy="loading">
      <div
        v-for="item in favorites"
        :key="item.id"
        class="fav-card"
        :class="{ gone: !item.available }">
        <div class="fav-info">
          <router-link v-if="item.available" class="fav-title fav-link" :to="'/knowledge/' + item.articleId">
            {{ item.title || '查看文章' }}
          </router-link>
          <div v-else class="fav-title">
            {{ item.title || '文章已被删除' }}
            <el-tag v-if="!item.available" size="small" type="info" effect="plain">不可查看</el-tag>
          </div>
          <div class="fav-summary" v-if="item.summary">{{ item.summary }}</div>
          <div class="fav-meta">
            <el-tag v-if="item.category" size="small" effect="light">{{ item.category }}</el-tag>
            <span class="fav-time">收藏于 {{ shortDate(item.createdAt) }}</span>
          </div>
        </div>
        <el-button class="remove-favorite" type="danger" size="small" text bg :loading="removing.has(item.articleId)" :aria-label="'取消收藏：' + (item.title || '已删除文章')" @click="unfavorite(item)">取消收藏</el-button>
      </div>
    </div>
    <AsyncPageState v-else-if="!loading && !loadError" type="empty" title="还没有收藏" description="把想继续阅读的文章加入收藏，就能在这里找到。"
      action-label="去知识库" @action="router.push('/knowledge')" />

    <div class="pager" v-if="total > pageSize">
      <el-pagination
        background
        layout="prev, pager, next"
        :page-size="pageSize"
        :total="total"
        :current-page="pageNum"
        @current-change="changePage" />
    </div>
  </div>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AsyncPageState from '@/components/AsyncPageState.vue'
import { getFavoriteList, removeFavorite } from '@/api/frontend'

const router = useRouter()
const favorites = ref([])
const loading = ref(true)
const loadError = ref(null)
const requestedPage = ref(1)
const removing = ref(new Set())
let favoriteRequest = 0

const loginToRead = () => {
  if (loadError.value?.needsLogin) {
    for (const key of ['token', 'username', 'nickname', 'role', 'userInfo']) sessionStorage.removeItem(key)
  }
  sessionStorage.setItem('redirect', '/favorites')
  router.push('/auth/login')
}
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

const loadFavorites = async (targetPage = pageNum.value) => {
  const requestId = ++favoriteRequest
  requestedPage.value = targetPage
  loading.value = true
  loadError.value = null
  try {
    const page = await getFavoriteList({ pageNum: targetPage, pageSize: pageSize.value }, { silentError: true })
    if (requestId !== favoriteRequest) return
    // 取消收藏把当前页清空了就退一页
    if (!page?.records?.length && targetPage > 1) {
      return await loadFavorites(Math.min(targetPage - 1, Math.max(1, Math.ceil((page?.total || 0) / pageSize.value))))
    }
    favorites.value = page?.records || []
    total.value = page?.total || 0
    pageNum.value = targetPage
  } catch (e) {
    if (requestId === favoriteRequest) {
      const status = e.response?.status
      loadError.value = {
        needsLogin: status === 401 || (status === 403 && !sessionStorage.getItem('token')),
      }
    }
  } finally {
    if (requestId === favoriteRequest) loading.value = false
  }
}

const changePage = (p) => {
  return loadFavorites(p)
}

const unfavorite = async (item) => {
  if (removing.value.has(item.articleId)) return
  removing.value.add(item.articleId)
  try {
    await removeFavorite(item.articleId)
    ElMessage.success('已取消收藏')
    await loadFavorites()
  } catch (e) {
    // 拦截器已提示原因
  } finally {
    removing.value.delete(item.articleId)
  }
}

// 文章详情在 /knowledge/:id，之前写的 /user/knowledge/:id 没有这条路由，点了直接被兜底重定向回首页
const goDetail = (item) => {
  if (!item.available) {
    ElMessage.warning('这篇文章已下架或被删除')
    return
  }
  router.push(`/knowledge/${item.articleId}`)
}

const shortDate = (v) => (v ? String(v).replace('T', ' ').slice(0, 10) : '—')

onMounted(() => { loadFavorites() })
onBeforeUnmount(() => { favoriteRequest++ })
</script>
<style scoped lang="scss">
.favorites-page {
  max-width: 860px;
  margin: 0 auto;
}
.async-page-state + .fav-list { margin-top: 16px; }

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;

  .head-left {
    display: flex;
    align-items: baseline;
    gap: 10px;

    h2 {
      margin: 0;
      font-size: 19px;
      color: #1f2329;
    }

    .head-note {
      font-size: 12.5px;
      color: #a8adb7;
    }
  }
}

.fav-list {
  min-height: 200px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.fav-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 16px 18px;
  background: #fff;
  border-radius: 14px;
  border: 1px solid var(--surface-border);
  transition: border-color 0.2s ease;

  &:hover {
    border-color: var(--primary-color);
  }

  &.gone {
    cursor: default;

    .fav-title {
      color: #a8adb7;
    }

    &:hover {
      border-color: var(--surface-border);
    }
  }
}

.fav-info {
  flex: 1;
  min-width: 0;
}

.fav-title {
  display: block;
  align-items: center;
  gap: 8px;
  font-size: 15.5px;
  font-weight: 600;
  color: #1f2329;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.fav-link::after { content: ''; position: absolute; inset: 0; border-radius: 14px; }
.fav-link:focus-visible { outline: none; }
.fav-link:focus-visible::after { outline: 2px solid var(--primary-hover); outline-offset: 3px; }
.remove-favorite { position: relative; z-index: 1; flex-shrink: 0; }
.fav-summary {
  margin: 6px 0 8px;
  font-size: 13px;
  color: var(--ink-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fav-meta {
  display: flex;
  align-items: center;
  gap: 10px;

  .fav-time {
    font-size: 12.5px;
    color: var(--ink-muted);
  }
}

.pager {
  display: flex;
  justify-content: center;
  padding: 20px 0 6px;
}
@media (max-width: 768px) {
  .page-head { flex-wrap: wrap; }
  .fav-card { flex-wrap: wrap; padding: 16px; }
  .fav-info { flex-basis: 100%; }
  .fav-meta { flex-wrap: wrap; }
  .remove-favorite { min-height: 44px; margin-left: auto; }
}
</style>

