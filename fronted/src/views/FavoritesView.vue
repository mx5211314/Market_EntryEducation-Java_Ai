<template>
  <div class="favorites-page">
    <div class="page-head">
      <div class="head-left">
        <h2>我的收藏</h2>
        <span class="head-note" v-if="total">共 {{ total }} 篇</span>
      </div>
      <el-button text bg @click="router.push('/knowledge')">去知识库找文章</el-button>
    </div>

    <div v-if="loadError" class="load-error" role="alert">
      <p>{{ loadError.needsLogin ? '登录状态已失效' : '收藏加载失败' }}</p>
      <span>{{ loadError.needsLogin ? '登录后即可继续查看收藏文章。' : favorites.length ? '已保留上次加载的收藏，请重新加载后再试。' : '请检查网络连接，然后重新加载。' }}</span>
      <el-button v-if="loadError.needsLogin" type="primary" @click="loginToRead">去登录</el-button>
      <el-button :loading="loading" @click="loadFavorites(requestedPage)">重新加载</el-button>
    </div>
    <div class="fav-list" v-loading="loading">
      <div
        v-for="item in favorites"
        :key="item.id"
        class="fav-card"
        :class="{ gone: !item.available }"
        @click="goDetail(item)">
        <div class="fav-info">
          <div class="fav-title">
            {{ item.title || '文章已被删除' }}
            <el-tag v-if="!item.available" size="small" type="info" effect="plain">不可查看</el-tag>
          </div>
          <div class="fav-summary" v-if="item.summary">{{ item.summary }}</div>
          <div class="fav-meta">
            <el-tag v-if="item.category" size="small" effect="light">{{ item.category }}</el-tag>
            <span class="fav-time">收藏于 {{ shortDate(item.createdAt) }}</span>
          </div>
        </div>
        <el-button type="danger" size="small" text bg @click.stop="unfavorite(item)">取消收藏</el-button>
      </div>

      <el-empty v-if="!loading && !loadError && !favorites.length" description="还没有收藏，去知识库挑几篇看看" />
    </div>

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
import { getFavoriteList, removeFavorite } from '@/api/frontend'

const router = useRouter()
const favorites = ref([])
const loading = ref(true)
const loadError = ref(null)
const requestedPage = ref(1)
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
  try {
    await removeFavorite(item.articleId)
    ElMessage.success('已取消收藏')
    loadFavorites()
  } catch (e) {
    // 拦截器已提示原因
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
.load-error {
  display: flex; align-items: center; flex-wrap: wrap; gap: 10px;
  margin-bottom: 16px; padding: 16px; border: 1px solid #e6d5b2; border-radius: 12px; background: #fffaf0;
  p { width: 100%; color: #805c20; font-weight: 600; }
  span { flex: 1; min-width: 180px; font-size: 14px; line-height: 1.7; color: #606266; }
}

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
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 16px 18px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 2px 12px rgba(31, 45, 61, 0.06);
  cursor: pointer;
  transition: transform 0.3s cubic-bezier(0.22, 1, 0.36, 1), box-shadow 0.3s;

  &:hover {
    transform: translateY(-2px);
    box-shadow: 0 8px 20px rgba(64, 158, 255, 0.12);
  }

  &.gone {
    cursor: default;

    .fav-title {
      color: #a8adb7;
    }

    &:hover {
      transform: none;
      box-shadow: 0 2px 12px rgba(31, 45, 61, 0.06);
    }
  }
}

.fav-info {
  flex: 1;
  min-width: 0;
}

.fav-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15.5px;
  font-weight: 600;
  color: #1f2329;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fav-summary {
  margin: 6px 0 8px;
  font-size: 13px;
  color: #909399;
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
    color: #b7bcc6;
  }
}

.pager {
  display: flex;
  justify-content: center;
  padding: 20px 0 6px;
}
</style>

