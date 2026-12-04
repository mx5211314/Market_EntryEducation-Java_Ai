import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'

const source = readFileSync(new URL('../src/views/AdminContentAuditView.vue', import.meta.url), 'utf8')
const compiled = transformSync(compileScript(parse(source).descriptor, { id: 'audit-regression' }).content,
  { format: 'cjs', target: 'es2022' }).code
const pending = () => {
  let resolve
  const promise = new Promise(done => { resolve = done })
  return { promise, resolve }
}
const audit = (overrides = {}) => {
  const notices = [], calls = []
  const api = {
    getAdminDiaryList: async params => { calls.push(params); return { records: [], total: 0 } },
    getAdminChatList: async () => ({ records: [{ id: 2, content: '问答' }], total: 1 }),
    getContentAuditLogs: async () => ({ records: [], total: 0 }),
    auditDiary: async (...args) => { calls.push(args); return { success: true } },
    auditChatMessage: async (...args) => { calls.push(args); return { success: true } },
    ...overrides,
  }
  const dependencies = {
    vue: { ...vue, onMounted() {}, onUnmounted() {} },
    'element-plus': { ElMessage: Object.fromEntries(['success', 'error', 'warning'].map(type => [type, message => notices.push({ type, message })])) },
    '@/api/admin': api,
  }
  const module = { exports: {} }
  new Function('require', 'module', 'exports', compiled)(name => dependencies[name], module, module.exports)
  const state = module.exports.default.setup({}, { expose() {} })
  return { state, notices, calls }
}

test('审核列表切换类型后丢弃旧请求，全部筛选不传无效状态', async () => {
  const old = pending()
  const { state } = audit({ getAdminDiaryList: () => old.promise })
  const first = state.loadRecords()
  state.contentType.value = 'chat'
  await state.resetPage()
  old.resolve({ records: [{ id: 1, content: '迟到日记' }], total: 10 })
  await first
  assert.equal(state.records.value[0].content, '问答')
  assert.equal(state.total.value, 1)
  const all = audit()
  all.state.auditStatus.value = -1
  await all.state.loadRecords()
  assert.equal('auditStatus' in all.calls[0], false)
})

test('审核驳回必填原因，成功提交内容版本并刷新列表', async () => {
  const { state, calls, notices } = audit()
  await state.openRecord({ id: 3, contentVersion: 'expected-version' })
  await state.submitDecision('reject')
  assert.equal(calls.length, 0)
  assert.equal(notices[0].type, 'warning')
  state.reason.value = '  请调整承诺收益的表述  '
  await state.submitDecision('reject')
  assert.deepEqual(calls[0], [3, 'reject', '请调整承诺收益的表述', 'expected-version'])
  assert.equal(state.drawer.value, false)
  assert.equal(state.saving.value, false)
  assert.equal(notices[1].type, 'success')
})

test('审核失败保留原因与抽屉，版本冲突要求刷新后重新查看', async () => {
  const { state, notices } = audit({ auditDiary: async () => { throw new Error('服务不可用') } })
  await state.openRecord({ id: 3, contentVersion: 'old' })
  state.reason.value = '保留原因'
  await state.submitDecision('reject')
  assert.equal(state.drawer.value, true)
  assert.equal(state.reason.value, '保留原因')
  assert.equal(notices.at(-1).type, 'error')
  const conflict = audit({ auditDiary: async () => { throw { response: { status: 409, data: { message: '内容已变化' } } } } })
  await conflict.state.openRecord({ id: 3, contentVersion: 'old' })
  await conflict.state.submitDecision('approve')
  assert.equal(conflict.state.drawer.value, false)
  assert.equal(conflict.notices[0].message, '内容已变化')
  assert.equal(conflict.calls.length, 1)
})

test('审核记录迟到不能覆盖新打开内容，网络失败单独显示', async () => {
  const old = pending()
  const { state } = audit({ getContentAuditLogs: params => params.contentId === 1
    ? old.promise : Promise.resolve({ records: [{ id: 22, reason: '第二条' }], total: 1 }) })
  const first = state.openRecord({ id: 1 })
  await state.openRecord({ id: 2 })
  old.resolve({ records: [{ id: 11, reason: '旧记录' }], total: 8 })
  await first
  assert.equal(state.history.value[0].id, 22)
  assert.equal(state.historyTotal.value, 1)
  const failed = audit({ getContentAuditLogs: async () => { throw new Error('断网') } })
  await failed.state.openRecord({ id: 3 })
  assert.equal(failed.state.historyError.value, '审核记录加载失败')
  assert.equal(failed.state.historyLoading.value, false)
})
