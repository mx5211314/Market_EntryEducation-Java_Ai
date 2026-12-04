<template>
  <section class="audit-page">
    <header class="page-header">
      <div><h1>内容审核</h1><p>查看日记与问答原文，记录人工审核结果和处理原因。</p></div>
      <el-button :loading="loading" @click="loadRecords">刷新列表</el-button>
    </header>
    <div class="filters">
      <el-radio-group v-model="contentType" @change="resetPage">
        <el-radio-button value="diary">投资日记</el-radio-button>
        <el-radio-button value="chat">问答记录</el-radio-button>
      </el-radio-group>
      <el-select v-model="auditStatus" aria-label="审核状态" style="width: 140px" @change="resetPage">
        <el-option label="待审核" :value="0" /><el-option label="已通过" :value="1" />
        <el-option label="已驳回" :value="2" /><el-option label="全部状态" :value="-1" />
      </el-select>
    </div>
    <el-alert v-if="loadError" :title="loadError" type="error" show-icon :closable="false" />
    <el-table :data="records" v-loading="loading" empty-text="当前筛选下没有内容">
      <el-table-column prop="id" label="编号" width="85" />
      <el-table-column prop="userId" label="用户编号" width="100" />
      <el-table-column label="内容" min-width="240">
        <template #default="{ row }"><strong v-if="row.title">{{ row.title }}</strong><div class="preview">{{ row.content }}</div></template>
      </el-table-column>
      <el-table-column v-if="contentType === 'chat'" label="角色" width="90">
        <template #default="{ row }">{{ row.role === 'assistant' ? '助手' : '用户' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }"><el-tag :type="statusType(row.auditStatus)">{{ statusText(row.auditStatus) }}</el-tag></template>
      </el-table-column>
      <el-table-column label="提交时间" width="175"><template #default="{ row }">{{ timeText(row.createdAt) }}</template></el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }"><el-button link type="primary" @click="openRecord(row)">查看并审核</el-button></template>
      </el-table-column>
    </el-table>
    <el-pagination class="pagination" v-model:current-page="pageNum" :page-size="20" :total="total"
      layout="total, prev, pager, next" @current-change="loadRecords" />
    <el-drawer v-model="drawer" title="内容详情与审核" size="min(720px, 100vw)" :before-close="beforeClose">
      <template v-if="selected">
        <h2>{{ selected.title || (selected.role === 'assistant' ? '助手回答' : '用户提问') }}</h2>
        <p class="metadata">用户 {{ selected.userId }} · {{ timeText(selected.createdAt) }} · {{ statusText(selected.auditStatus) }}</p>
        <p class="content-body">{{ selected.content }}</p>
        <dl v-if="selectedType === 'diary'" class="diary-details">
          <template v-for="field in diaryFields" :key="field.key">
            <template v-if="selected[field.key] != null && selected[field.key] !== ''"><dt>{{ field.label }}</dt><dd>{{ selected[field.key] }}</dd></template>
          </template>
        </dl>
        <p v-if="selected.auditReason" class="metadata">当前处理说明：{{ selected.auditReason }}</p>
        <el-input v-model="reason" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="处理原因（驳回必填）" aria-label="审核原因" :disabled="saving" />
        <div class="decision-actions">
          <el-button type="success" :loading="saving" @click="submitDecision('approve')">审核通过</el-button>
          <el-button type="danger" :disabled="saving" @click="submitDecision('reject')">驳回并记录原因</el-button>
        </div>
        <p class="metadata">驳回的问答消息将在用户历史中隐藏原文，并从后续模型上下文移除。日记保留给作者修改，修改后重新进入待审核。</p>
        <h3>审核操作记录</h3>
        <el-alert v-if="historyError" :title="historyError" type="error" :closable="false" />
        <el-button v-if="historyError" text @click="loadHistory">重试加载记录</el-button>
        <div v-loading="historyLoading">
          <p v-if="!history.length && !historyLoading && !historyError" class="metadata">暂无人工审核记录</p>
          <article v-for="log in history" :key="log.id" class="history-entry">
            <strong>{{ statusText(log.auditStatus) }}</strong> · 管理员 {{ log.auditBy }} · {{ timeText(log.auditAt) }}
            <p>{{ log.reason || '未填写备注' }}</p>
            <details><summary>查看当时内容</summary><p class="content-body">{{ snapshotText(log.contentSnapshot) }}</p></details>
          </article>
        </div>
        <el-pagination v-if="historyTotal > 20" v-model:current-page="historyPage" :page-size="20" :total="historyTotal" layout="prev, pager, next" @current-change="loadHistory" />
      </template>
    </el-drawer>
  </section>
</template>

<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { ElMessage } from 'element-plus'
import { getAdminDiaryList, getAdminChatList, auditDiary, auditChatMessage, getContentAuditLogs } from '@/api/admin'

const contentType = ref('diary')
const auditStatus = ref(0)
const pageNum = ref(1)
const records = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref('')
const drawer = ref(false)
const selected = ref(null)
const selectedType = ref('diary')
const reason = ref('')
const saving = ref(false)
const history = ref([])
const historyPage = ref(1)
const historyTotal = ref(0)
const historyLoading = ref(false)
const historyError = ref('')
let listRevision = 0
let detailRevision = 0
let historyRevision = 0
const diaryFields = [
  { key: 'symbol', label: '标的' }, { key: 'direction', label: '操作' }, { key: 'sellPlan', label: '卖出条件' },
  { key: 'reasonTags', label: '决策理由' }, { key: 'reviewNote', label: '回顾备注' }, { key: 'aiReview', label: 'AI 复盘' }
]
const statusText = status => ['待审核', '已通过', '已驳回'][status ?? 0] || '未知状态'
const statusType = status => ['warning', 'success', 'danger'][status ?? 0] || 'info'
const timeText = value => value ? String(value).replace('T', ' ').slice(0, 19) : '—'
const snapshotText = value => {
  try {
    const record = JSON.parse(value)
    return [record.title, record.content, ...diaryFields.filter(field => record[field.key])
      .map(field => `${field.label}：${record[field.key]}`)].filter(Boolean).join('\n\n')
  } catch { return '内容快照无法读取' }
}
const loadRecords = async () => {
  const revision = ++listRevision
  loading.value = true
  loadError.value = ''
  records.value = []
  total.value = 0
  try {
    const fetchList = contentType.value === 'diary' ? getAdminDiaryList : getAdminChatList
    const response = await fetchList({ pageNum: pageNum.value, pageSize: 20,
      ...(auditStatus.value === -1 ? {} : { auditStatus: auditStatus.value }) })
    if (revision !== listRevision) return
    records.value = response.records
    total.value = response.total
  } catch {
    if (revision === listRevision) loadError.value = '审核列表加载失败，请刷新重试'
  } finally {
    if (revision === listRevision) loading.value = false
  }
}
const resetPage = () => { pageNum.value = 1; return loadRecords() }
const openRecord = row => {
  detailRevision++
  selected.value = row
  selectedType.value = contentType.value
  reason.value = ''
  drawer.value = true
  historyPage.value = 1
  history.value = []
  return loadHistory()
}
const loadHistory = async () => {
  const revision = ++historyRevision
  const detail = detailRevision
  const record = selected.value
  if (!record) return
  historyLoading.value = true
  historyError.value = ''
  history.value = []
  historyTotal.value = 0
  try {
    const response = await getContentAuditLogs({ contentType: selectedType.value, contentId: record.id, pageNum: historyPage.value, pageSize: 20 })
    if (detail !== detailRevision || revision !== historyRevision) return
    history.value = response.records
    historyTotal.value = response.total
  } catch {
    if (detail === detailRevision && revision === historyRevision) historyError.value = '审核记录加载失败'
  } finally {
    if (detail === detailRevision && revision === historyRevision) historyLoading.value = false
  }
}
const beforeClose = done => { if (!saving.value) { detailRevision++; done() } }
const submitDecision = async action => {
  if (saving.value || !selected.value) return
  if (action === 'reject' && !reason.value.trim()) { ElMessage.warning('请填写驳回原因'); return }
  const record = selected.value
  const detail = detailRevision
  const decide = selectedType.value === 'diary' ? auditDiary : auditChatMessage
  saving.value = true
  try {
    const response = await decide(record.id, action, reason.value.trim(), record.contentVersion)
    if (response.success !== true) throw new Error('审核未保存')
    ElMessage.success(action === 'approve' ? '已审核通过' : '已驳回并记录原因')
    if (detail === detailRevision) drawer.value = false
    await loadRecords()
  } catch (error) {
    ElMessage.error(error.response?.data?.message || error.message || '审核失败，请重试')
    if ([404, 409].includes(error.response?.status)) { drawer.value = false; await loadRecords() }
  } finally { saving.value = false }
}
onMounted(loadRecords)
onUnmounted(() => { listRevision++; detailRevision++; historyRevision++ })
</script>

<style scoped>
.audit-page { max-width: 1280px; margin: 0 auto; }
.page-header { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 24px; }
h1 { margin: 0 0 8px; font-size: 24px; color: #243247; }
.page-header p, .metadata { color: #66758a; font-size: 13px; line-height: 1.7; }
.page-header p { margin: 0; }
.filters { display: flex; gap: 16px; flex-wrap: wrap; margin-bottom: 20px; }
.preview { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; white-space: pre-wrap; overflow-wrap: anywhere; }
.pagination { margin-top: 20px; justify-content: flex-end; }
.content-body { white-space: pre-wrap; overflow-wrap: anywhere; line-height: 1.8; }
.diary-details { display: grid; grid-template-columns: 80px minmax(0, 1fr); gap: 8px 16px; font-size: 14px; line-height: 1.7; }
dt { color: #66758a; }
dd { margin: 0; white-space: pre-wrap; overflow-wrap: anywhere; }
.decision-actions { display: flex; flex-wrap: wrap; gap: 12px; margin: 16px 0; }
.decision-actions :deep(.el-button + .el-button) { margin-left: 0; }
.history-entry { border-bottom: 1px solid #e8edf3; padding: 16px 0; font-size: 13px; line-height: 1.7; }
summary { cursor: pointer; color: #3979bf; }
@media (max-width: 600px) { .page-header { align-items: flex-start; } .pagination { overflow-x: auto; justify-content: flex-start; } }
</style>
