<template>
  <div class="admin-page">
    <div class="page-card">
      <div class="card-head">
        <div class="head-left">
          <h2>文章管理</h2>
          <span class="head-note">共 {{ total }} 篇</span>
        </div>
        <div class="filters">
          <el-input
            v-model="keyword"
            placeholder="搜索标题 / 摘要 / 分类 / 标签"
            aria-label="搜索文章标题、摘要、分类或标签"
            clearable
            class="f-search"
            @keyup.enter="applyFilter"
            @clear="applyFilter">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-select v-model="status" placeholder="状态" aria-label="筛选文章状态" clearable class="f-select" @change="applyFilter">
            <el-option label="草稿" :value="0" />
            <el-option label="已发布" :value="1" />
            <el-option label="已下架" :value="2" />
          </el-select>
          <el-button :loading="loading" @click="applyFilter">查询</el-button>
          <el-button type="primary" @click="openCreate">新建文章</el-button>
        </div>
      </div>

      <div v-if="loadError && articles.length" class="load-error" role="alert">
        <p>{{ loadError }}</p>
        <span>{{ articles.length ? '筛选未更新，以下为上次成功加载的结果。' : '请检查网络连接后重试。' }}</span>
        <el-button v-if="articles.length" :loading="loading" @click="loadArticles(requestedPage)">重新加载</el-button>
      </div>
      <AsyncPageState v-if="loading && !articles.length" type="loading" title="正在加载文章列表" description="文章和筛选结果马上就会显示。" />
      <AsyncPageState v-else-if="loadError && !articles.length" type="error" title="文章列表加载失败" :description="loadError"
        action-label="重新加载" :loading="loading" @action="loadArticles(requestedPage)" />
      <el-table v-else :data="articles" v-loading="loading" class="article-table" :aria-busy="loading">
        <el-table-column v-if="!isNarrow" prop="id" label="ID" width="70" />
        <el-table-column label="文章" :min-width="isNarrow ? 144 : 300">
          <template #default="{ row }">
            <div class="cell-article">
              <el-image v-if="row.coverImage" :src="row.coverImage" fit="cover" class="ca-cover" />
              <div v-else class="ca-cover ca-placeholder"><el-icon><Picture /></el-icon></div>
              <div class="ca-text">
                <b>{{ row.title }}</b>
                <span>{{ row.summary || '暂无摘要' }}</span>
                <span v-if="isNarrow && row.category">{{ row.category }}</span>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column v-if="!isNarrow" prop="category" label="分类" width="110">
          <template #default="{ row }">{{ row.category || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" :width="isNarrow ? 76 : 95">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" effect="light">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="!isNarrow" prop="readCount" label="阅读" width="80">
          <template #default="{ row }">{{ row.readCount || 0 }}</template>
        </el-table-column>
        <el-table-column v-if="!isNarrow" label="创建时间" width="120">
          <template #default="{ row }">{{ shortDate(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" :width="isNarrow ? 80 : 210" fixed="right">
          <template #default="{ row }">
            <el-dropdown v-if="isNarrow" trigger="click" @command="command => handleRowCommand(command, row)">
              <el-button text type="primary" :aria-label="row.title + '的更多操作'">更多</el-button>
              <template #dropdown><el-dropdown-menu>
                <el-dropdown-item command="edit">编辑</el-dropdown-item>
                <el-dropdown-item command="status">{{ row.status === 1 ? '下架' : '发布' }}</el-dropdown-item>
                <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
              </el-dropdown-menu></template>
            </el-dropdown>
            <template v-else>
            <el-button size="small" text bg @click="openEdit(row)">编辑</el-button>
            <el-button size="small" text bg type="warning" @click="toggleStatus(row)">
              {{ row.status === 1 ? '下架' : '发布' }}
            </el-button>
            <el-button size="small" text bg type="danger" @click="removeArticle(row)">删除</el-button>
            </template>
          </template>
        </el-table-column>
        <template #empty>
          <AsyncPageState type="empty" :title="hasFilter ? '没有符合条件的文章' : '还没有文章'"
            :description="hasFilter ? '换一个关键词或清除筛选条件后重试。' : '新建一篇文章后，用户就能在知识库中阅读。'"
            :action-label="hasFilter ? '清除筛选' : '新建文章'" @action="handleEmptyAction" />
        </template>
      </el-table>

      <div class="pager" v-if="total > pageSize">
        <el-pagination
          background
          :layout="isNarrow ? 'prev, pager, next' : 'prev, pager, next, jumper'"
          :pager-count="5"
          :page-size="pageSize"
          :total="total"
          :current-page="pageNum"
          @current-change="changePage" />
      </div>
    </div>

    <!-- 新建/编辑弹窗 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="min(950px, calc(100vw - 24px))" class="article-edit-dialog"
      :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" destroy-on-close>
      <el-form label-width="80px" :label-position="isNarrow ? 'top' : 'right'" :disabled="saving || articleDraftNotice">
        <div v-if="articleDraftNotice" class="article-draft-notice" role="status">
          <span>发现一份 {{ form.id ? '未保存的文章编辑' : '未保存的新文章' }} 草稿。</span>
          <button type="button" :disabled="saving" @click="restoreArticleDraft">恢复草稿</button>
          <button type="button" :disabled="saving" @click="discardArticleDraft">清除草稿</button>
        </div>
        <el-form-item label="标题">
          <el-input v-model="form.title" />
        </el-form-item>
        <el-form-item label="分类">
          <!-- 分类直接读库里已有的，输入新词也能建，前台侧边栏会自动多出一项 -->
          <el-select v-model="form.category" placeholder="选择或输入分类" filterable allow-create default-first-option>
            <el-option v-for="cat in categories" :key="cat" :label="cat" :value="cat" />
          </el-select>
        </el-form-item>
        <el-form-item label="摘要">
          <el-input v-model="form.summary" type="textarea" :rows="2" maxlength="500" show-word-limit
            placeholder="列表页和详情页顶部展示，留空则不显示摘要卡片" />
        </el-form-item>
        <el-form-item label="封面图">
          <div class="cover-field">
            <el-upload
              :show-file-list="false"
              action="/api/upload?cover=true"
              accept="image/*"
              :headers="uploadHeaders"
              :on-success="handleCoverSuccess"
              :on-error="handleCoverError">
              <el-button>上传图片</el-button>
            </el-upload>
            <el-input v-model="form.coverImage" placeholder="也可直接粘贴图片 URL，留空则用默认渐变背景" />
            <el-image v-if="form.coverImage" :src="form.coverImage" fit="cover" class="cover-preview" />
          </div>
          <div class="field-tip">
            建议 16:9 横图、宽度 1200px 以上（如 1200×675）。上传后服务端会自动从中心裁成 16:9 并压到 1200×675，比例不对的图会被截掉多余的边。
          </div>
        </el-form-item>
        <el-form-item label="标签">
          <el-input v-model="form.tags" placeholder="多个标签用英文逗号分隔，如：开户,风险,新手" />
        </el-form-item>
        <el-form-item label="内容">
          <ArticleEditor v-model="form.content" :disabled="saving || articleDraftNotice" />
        </el-form-item>
        <el-form-item label="作者">
          <el-input v-model="form.author" placeholder="默认管理员" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="closeArticleEditor">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="articleDraftNotice" @click="saveArticle">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount, defineAsyncComponent, h } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Picture } from '@element-plus/icons-vue'
import { getArticleCategories } from '@/api/frontend'
import {
  getAdminArticleList, createArticle, updateArticle,
  updateArticleStatus, deleteArticle
} from '@/api/admin'
import { useNarrowScreen } from '@/utils/useNarrowScreen'
import AsyncPageState from '@/components/AsyncPageState.vue'

// 打开编辑弹窗时才下载编辑器和样式；慢网展示状态，加载失败可重试。
let retryArticleEditorLoad = null
const ArticleEditor = defineAsyncComponent({
  loader: () => import('@/components/ArticleEditor.vue'),
  loadingComponent: {
    render: () => h('div', { class: 'editor-loading', role: 'status', 'aria-live': 'polite' }, '正在加载文章编辑器…')
  },
  errorComponent: {
    render: () => h('div', { class: 'editor-load-error', role: 'alert' }, [
      h('span', '编辑器暂时无法加载，文章内容仍保留。'),
      h('button', { type: 'button', onClick: () => retryArticleEditorLoad?.() }, '重试加载')
    ])
  },
  delay: 180,
  timeout: 30000,
  onError(_error, retry, fail) {
    retryArticleEditorLoad = retry
    fail()
  }
})

const isNarrow = useNarrowScreen()
const articles = ref([])
const categories = ref([])
const loading = ref(true)
const loadError = ref('')
const requestedPage = ref(1)
let listRequest = 0
const keyword = ref('')
const status = ref(null)
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const saving = ref(false)
const dialogVisible = ref(false)
const dialogTitle = ref('')
const form = ref({ id: null, title: '', category: '', summary: '', coverImage: '', tags: '', content: '', author: '' })
const editableArticleFields = ['title', 'category', 'summary', 'coverImage', 'tags', 'content', 'author']
const articleDraftFields = source => Object.fromEntries(editableArticleFields.map(key => [key, typeof source?.[key] === 'string' ? source[key] : '']))
const articleBaseline = ref(JSON.stringify(articleDraftFields(form.value)))
const pendingArticleDraft = ref(null)
const articleDraftNotice = computed(() => !!pendingArticleDraft.value)
let initializingArticleForm = false
const articleDraftPrefix = (() => {
  try {
    const username = sessionStorage.getItem('username') || JSON.parse(sessionStorage.getItem('userInfo') || '{}').username
    return username ? 'admin-article-draft:' + encodeURIComponent(username) : null
  } catch { return null }
})()
// 每篇文章单独暂存，新建文章使用独立的 new 槽位。
const articleDraftKey = computed(() => articleDraftPrefix
  ? articleDraftPrefix + ':' + (form.value.id == null ? 'new' : encodeURIComponent(String(form.value.id)))
  : null)
const readArticleDraft = () => {
  const key = articleDraftKey.value
  if (!key) return null
  try {
    const draft = JSON.parse(localStorage.getItem(key) || 'null')
    const age = Date.now() - draft?.savedAt
    if (draft?.version !== 1 || String(draft.articleId ?? 'new') !== String(form.value.id ?? 'new') || !Number.isFinite(age) || age < 0 || age >= 7 * 86400000 || !draft.form || typeof draft.form !== 'object') {
      localStorage.removeItem(key)
      return null
    }
    return draft
  } catch { return null }
}
const persistArticleDraft = () => {
  const key = articleDraftKey.value
  if (!dialogVisible.value || !key || saving.value || initializingArticleForm || pendingArticleDraft.value) return
  const fields = articleDraftFields(form.value)
  try {
    if (JSON.stringify(fields) === articleBaseline.value) localStorage.removeItem(key)
    else localStorage.setItem(key, JSON.stringify({ version: 1, articleId: form.value.id ?? null, savedAt: Date.now(), form: fields }))
  } catch { /* 编辑不依赖本地暂存 */ }
}
const discardArticleDraft = () => {
  try { if (articleDraftKey.value) localStorage.removeItem(articleDraftKey.value) } catch { /* 继续编辑 */ }
  pendingArticleDraft.value = null
}
const restoreArticleDraft = () => {
  if (saving.value) return
  const draft = readArticleDraft()
  if (!draft) { pendingArticleDraft.value = null; return }
  initializingArticleForm = true
  form.value = { ...form.value, ...articleDraftFields(draft.form) }
  pendingArticleDraft.value = null
  initializingArticleForm = false
  persistArticleDraft()
}
watch(form, persistArticleDraft, { deep: true, flush: 'sync' })
const hasFilter = computed(() => !!keyword.value || status.value != null)
// el-upload 走原生请求，不经过 axios 拦截器，得自己带上 token
const uploadHeaders = computed(() => ({
  Authorization: 'Bearer ' + sessionStorage.getItem('token')
}))

const handleCoverSuccess = (res) => {
  if (res?.errno === 0 && res.data?.url) {
    form.value.coverImage = res.data.url
    ElMessage.success('封面上传成功')
  } else {
    ElMessage.error(res?.msg || '封面上传失败')
  }
}

const handleCoverError = () => {
  ElMessage.error('封面上传失败，请检查登录状态和图片格式')
}

const loadArticles = async (targetPage = pageNum.value) => {
  const requestId = ++listRequest
  requestedPage.value = targetPage
  loading.value = true
  loadError.value = ''
  try {
    const page = await getAdminArticleList({
      pageNum: targetPage,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      status: status.value == null ? undefined : status.value
    })
    if (requestId !== listRequest) return
    if (!page?.records?.length && targetPage > 1) {
      return await loadArticles(Math.min(targetPage - 1, Math.max(1, Math.ceil((page?.total || 0) / pageSize.value))))
    }
    articles.value = page?.records || []
    total.value = page?.total || 0
    pageNum.value = targetPage
  } catch (e) {
    if (requestId === listRequest) loadError.value = '文章列表加载失败'
  } finally {
    if (requestId === listRequest) loading.value = false
  }
}

const applyFilter = () => loadArticles(1)
const handleEmptyAction = () => {
  if (hasFilter.value) {
    keyword.value = ''
    status.value = null
    loadArticles(1)
  } else openCreate()
}
const changePage = p => loadArticles(p)

const loadCategories = async () => {
  try {
    categories.value = (await getArticleCategories()) || []
  } catch (e) {
    console.error('加载分类失败:', e)
  }
}

const openCreate = () => {
  initializingArticleForm = true
  dialogTitle.value = '新建文章'
  form.value = { id: null, title: '', category: '', summary: '', coverImage: '', tags: '', content: '', author: '' }
  articleBaseline.value = JSON.stringify(articleDraftFields(form.value))
  pendingArticleDraft.value = readArticleDraft()
  initializingArticleForm = false
  dialogVisible.value = true
}

const openEdit = (row) => {
  initializingArticleForm = true
  dialogTitle.value = '编辑文章'
  form.value = { ...row }
  articleBaseline.value = JSON.stringify(articleDraftFields(form.value))
  pendingArticleDraft.value = readArticleDraft()
  initializingArticleForm = false
  dialogVisible.value = true
}

const closeArticleEditor = () => {
  if (saving.value) return
  persistArticleDraft()
  dialogVisible.value = false
}

const saveArticle = async () => {
  if (saving.value || articleDraftNotice.value) return
  if (!form.value.title || !form.value.content) {
    ElMessage.warning('请填写标题和内容')
    return
  }
  saving.value = true
  try {
    const result = form.value.id
      ? await updateArticle(form.value.id, form.value)
      : await createArticle(form.value)
    if (result?.indexSynced === false) ElMessage.warning(result.indexMessage || '文章已保存，知识库索引同步失败')
    else ElMessage.success('保存成功')
    discardArticleDraft()
    dialogVisible.value = false
    if (!form.value.id) pageNum.value = 1
    loadArticles()
    loadCategories()
  } catch (e) {
    // 拦截器已提示后端返回的原因
  } finally {
    saving.value = false
  }
}

const toggleStatus = async (row) => {
  const next = row.status === 1 ? 2 : 1
  try {
    const result = await updateArticleStatus(row.id, next)
    if (result?.indexSynced === false) ElMessage.warning(result.message)
    else ElMessage.success(next === 1 ? '已发布' : '已下架')
    loadArticles()
  } catch (e) {
    // 同上
  }
}

const removeArticle = async (row) => {
  try {
    await ElMessageBox.confirm(`删除后无法恢复，确定删除「${row.title}」？`, '删除文章', {
      type: 'warning', confirmButtonText: '确定删除', confirmButtonClass: 'el-button--danger'
    })
  } catch (e) {
    return
  }
  try {
    const result = await deleteArticle(row.id)
    if (result?.indexSynced === false) ElMessage.warning(result.message)
    else ElMessage.success('已删除')
    loadArticles()
  } catch (e) {
    // 同上
  }
}

const shortDate = (v) => (v ? String(v).replace('T', ' ').slice(0, 10) : '—')
const statusText = (s) => ['草稿', '已发布', '已下架'][s] || '未知'
const statusType = (s) => (s === 1 ? 'success' : s === 2 ? 'info' : 'warning')
const handleRowCommand = (command, row) => {
  if (command === 'edit') return openEdit(row)
  if (command === 'status') return toggleStatus(row)
  if (command === 'delete') return removeArticle(row)
}

onMounted(() => {
  window.addEventListener('beforeunload', persistArticleDraft)
  loadArticles()
  loadCategories()
})
onBeforeUnmount(() => {
  persistArticleDraft()
  window.removeEventListener('beforeunload', persistArticleDraft)
  listRequest++
})
</script>

<style scoped lang="scss">
.admin-page {
  max-width: 1180px;
  margin: 0 auto;
}

.page-card {
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 2px 12px rgba(31, 45, 61, 0.06);
  padding: 20px 22px 8px;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;

  .head-left {
    display: flex;
    align-items: baseline;
    gap: 10px;

    h2 {
      margin: 0;
      font-size: 17px;
      color: #1f2329;
    }

    .head-note {
      font-size: 12.5px;
      color: #a8adb7;
    }
  }

  .filters {
    display: flex;
    flex-wrap: wrap;
    max-width: 100%;
    align-items: center;
    gap: 10px;

    .f-search {
      width: 250px;
    }

    .f-select {
      width: 112px;
    }
  }
}

.article-table {
  width: 100%;

  .cell-article {
    display: flex;
    align-items: center;
    gap: 12px;

    .ca-cover {
      width: 72px;
      height: 41px;
      border-radius: 6px;
      flex-shrink: 0;
    }

    .ca-placeholder {
      display: flex;
      align-items: center;
      justify-content: center;
      color: #c8cdd6;
      background: linear-gradient(135deg, rgba(64, 158, 255, 0.08), rgba(103, 194, 58, 0.06));
    }

    .ca-text {
      display: flex;
      flex-direction: column;
      gap: 3px;
      min-width: 0;

      b {
        font-size: 13.5px;
        color: #1f2329;
      }

      // 摘要只留一行，否则每行高度不一，表格会像被撑开
      span {
        font-size: 12px;
        color: #a8adb7;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
    }
  }
}

.pager {
  display: flex;
  justify-content: center;
  padding: 18px 0 14px;
}

.cover-field {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}

.cover-preview {
  width: 96px;
  height: 54px;
  border-radius: 6px;
  flex-shrink: 0;
}

.field-tip {
  width: 100%;
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.6;
  color: #999;
}
.load-error {
  display: flex; align-items: center; flex-wrap: wrap; gap: 10px; padding: 14px; margin-bottom: 16px;
  border: 1px solid #e6d5b2; border-radius: 10px; background: #fffaf0; color: #805c20;
  p { width: 100%; font-weight: 600; }
  span { flex: 1; min-width: 160px; font-size: 13px; line-height: 1.7; }
}
.editor-loading, .editor-load-error {
  display: flex; align-items: center; flex-wrap: wrap; gap: 10px; min-height: 64px; padding: 14px;
  border: 1px solid #dfe6ed; border-radius: 8px; color: #526174; background: #f8fafc;
  line-height: 1.6;
}
.editor-load-error { color: #8a3f36; background: #fff7f5; border-color: #f0d5cf; }
.editor-load-error button { min-height: 40px; padding: 0 12px; border: 1px solid currentColor; border-radius: 6px; color: inherit; background: #fff; cursor: pointer; }
.editor-load-error button:focus-visible { outline: 2px solid #245f9e; outline-offset: 2px; }
.article-draft-notice { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 12px; margin-bottom: 18px; padding: 12px 14px; border: 1px solid var(--surface-border); border-radius: 10px; background: #f6faff; color: #40556c; font-size: 13px; line-height: 1.7; }
.article-draft-notice span { flex: 1 1 220px; }
.article-draft-notice button { min-height: var(--control-height-touch); padding: 0 12px; border: 1px solid #cad8e6; border-radius: var(--radius-md); background: #fff; color: #245f9e; font: inherit; cursor: pointer; }
.article-draft-notice button:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 3px; }
@media (max-width: 768px) {
  .page-card { padding: 16px 14px 8px; }
  .card-head .filters {
    width: 100%; gap: 8px;
    .f-search { width: 100%; flex-basis: 100%; }
    .f-select { width: 100%; }
    .el-button { margin-left: 0; min-height: 44px; flex: 1; }
  }
  .article-table .cell-article {
    .ca-cover { display: none; }
    .ca-text b { overflow-wrap: anywhere; }
    .ca-text span { color: #64748b; }
  }
  .article-table :deep(.el-table__cell .cell) { padding: 0 6px; }
  .article-table :deep(.el-dropdown .el-button) { min-height: 44px; }
  .cover-field { flex-wrap: wrap; }
  .cover-field .el-input { flex: 1 1 100%; }
}
</style>
