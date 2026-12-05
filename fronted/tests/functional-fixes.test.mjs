import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'
import { rememberOAuthState, consumeOAuthState } from '../src/utils/oauth.js'
import { createChatStreamParser } from '../src/utils/chatStream.js'

const storage = () => {
  const entries = new Map()
  return { getItem: key => entries.get(key) ?? null, setItem: (key, value) => entries.set(key, value), removeItem: key => entries.delete(key) }
}

test('授权回跳只接受同一浏览器十分钟内发起的 state，且不可重放', () => {
  const browser = storage()
  rememberOAuthState('https://github.com/authorize?state=expected', browser, 1000)
  assert.equal(consumeOAuthState('expected', storage(), 1001), false)
  assert.equal(consumeOAuthState('expected', browser, 1001), true)
  assert.equal(consumeOAuthState('expected', browser, 1002), false)
  rememberOAuthState('https://github.com/authorize?state=next', browser, 1000)
  assert.equal(consumeOAuthState('wrong', browser, 1001), false)
  rememberOAuthState('https://github.com/authorize?state=next', browser, 1000)
  assert.equal(consumeOAuthState('next', browser, 601000), false)
  assert.throws(() => rememberOAuthState('https://github.com/authorize', browser, 1000))
})

test('SSE 在任意分片下保留中文、换行、来源和完成事件', () => {
  const payload = 'event:sources\r\ndata:[{"title":"交易规则","articleId":"1"}]\r\n\r\n'
    + 'data:{"content":"正文\\n风险提示：谨慎决策\\n法规来源：资料"}\n\n'
    + 'event:done\ndata:{"sessionId":"owned"}\n\n'
  const events = []
  const parser = createChatStreamParser(event => events.push(event))
  for (const char of payload) parser.push(char)
  parser.finish()
  assert.deepEqual(events.map(value => value.event), ['sources', 'message', 'done'])
  assert.equal(JSON.parse(events[0].data)[0].title, '交易规则')
  assert.equal(JSON.parse(events[1].data).content, '正文\n风险提示：谨慎决策\n法规来源：资料')
})

test('SSE 错误保持独立事件，不能作为成功回答文字', () => {
  const events = []
  const parser = createChatStreamParser(event => events.push(event))
  parser.push('event:error\ndata:{"message":"回复生成失败，请重试"}\n\n')
  parser.finish()
  assert.equal(events.length, 1)
  assert.equal(events[0].event, 'error')
  assert.equal(JSON.parse(events[0].data).message, '回复生成失败，请重试')
})

// 执行实际 Vue 组件的 setup 和保存处理，仅替换网络及提示，验证用户输入的保留行为。
const source = readFileSync(new URL('../src/views/DiaryView.vue', import.meta.url), 'utf8')
const script = compileScript(parse(source).descriptor, { id: 'diary-regression' }).content
const compiled = transformSync(script, { format: 'cjs', target: 'es2022' }).code

const diary = (response, reject = false) => {
  const notices = []
  const calls = { saves: 0, reloads: 0 }
  const saveRequest = async () => {
    calls.saves++
    if (reject) throw new Error('网络已断开')
    return response
  }
  const api = {
    createDiary: saveRequest, updateDiary: saveRequest,
    getDiaryList: async () => { calls.reloads++; return { records: [], total: 0 } },
    getDiaryStats: async () => ({}), getDiaryPending: async () => [],
  }
  const module = { exports: {} }
  const dependencies = {
    vue: { ...vue, onMounted() {}, onUnmounted() {}, watch() {} },
    'vue-router': { useRouter: () => ({ push() {} }), onBeforeRouteLeave() {} },
    'element-plus': { ElMessage: Object.fromEntries(['success', 'warning', 'error'].map(type => [type, message => notices.push({ type, message })])), ElMessageBox: {} },
    '@element-plus/icons-vue': {}, '@/utils/charts': {}, '@/utils/charts/dashboard': {}, '@/utils/charts/diary': {}, '@/utils/charts/assessment': {}, '@/utils/charts/sim-trade': {}, '@/api/frontend': api,
  }
  new Function('require', 'module', 'exports', compiled)(name => {
    assert.ok(name in dependencies, '未知依赖：' + name)
    return dependencies[name]
  }, module, module.exports)
  const state = module.exports.default.setup({}, { expose() {} })
  state.openEdit({ id: 1, recordType: 'quick', title: '用户标题', content: '保留的正文' })
  return { state, notices, calls, api }
}

test('日记被后端拒绝时保留编辑框和内容，不显示成功或刷新列表', async () => {
  const { state, notices, calls } = diary({ success: false, message: '内容未通过预检' })
  await state.save()
  assert.equal(state.drawer.value, true)
  assert.equal(state.form.value.content, '保留的正文')
  assert.equal(state.saving.value, false)
  assert.equal(calls.reloads, 0)
  assert.deepEqual(notices, [{ type: 'error', message: '内容未通过预检' }])
})

test('日记请求异常时保留编辑框和内容', async () => {
  const { state, notices } = diary(null, true)
  await state.save()
  assert.equal(state.drawer.value, true)
  assert.equal(state.form.value.content, '保留的正文')
  assert.equal(notices[0].type, 'error')
})

test('标题非空但正文空白时直接提示，不发起保存', async () => {
  const { state, notices, calls } = diary({ success: true })
  state.form.value.content = '   '
  await state.save()
  assert.equal(calls.saves, 0)
  assert.equal(state.drawer.value, true)
  assert.deepEqual(notices, [{ type: 'warning', message: '请填写日记内容' }])
})

test('日记保存成功后才关闭编辑框并刷新列表', async () => {
  const { state, notices, calls } = diary({ success: true })
  await state.save()
  assert.equal(state.drawer.value, false)
  assert.equal(calls.reloads, 1)
  assert.deepEqual(notices, [{ type: 'success', message: '保存成功' }])
})

test('无记录时不显示纪律评分，有记录的零分仍是有效低分', () => {
  const { state } = diary({ success: true })
  state.stats.value = { total: 0, disciplineScore: 0 }
  assert.equal(state.hasDisciplineScore.value, false)
  assert.equal(state.hasEntries.value, false)
  assert.equal(state.planRateText.value, '暂无数据')
  state.stats.value = { total: 1, disciplineScore: 0 }
  assert.equal(state.hasDisciplineScore.value, true)
  assert.equal(state.hasEntries.value, true)
  assert.equal(state.planRateText.value, '暂无数据')
  state.stats.value.planRate = 0
  state.stats.value.executeRate = 0
  assert.equal(state.planRateText.value, '0%')
  assert.equal(state.executeRateText.value, '0%')
  assert.equal(state.scoreClass(0), 'low')
  assert.equal(state.scoreText(0), '决策偏随性，先从写卖出条件开始')
})

test('日记首次加载失败保留错误状态，重试成功后才确认空记录', async () => {
  const { state, api } = diary({ success: true })
  api.getDiaryList = async () => { throw new Error('网络已断开') }
  await state.loadAll()
  assert.equal(state.loadError.value, true)
  assert.equal(state.listLoaded.value, false)
  assert.equal(state.listLoading.value, false)
  api.getDiaryList = async () => ({ records: [], total: 0 })
  await state.loadAll()
  assert.equal(state.loadError.value, false)
  assert.equal(state.listLoaded.value, true)
  assert.equal(state.hasEntries.value, false)
})

test('已有日记刷新失败时保留列表和统计', async () => {
  const { state, api } = diary({ success: true })
  api.getDiaryList = async () => ({ records: [{ id: 1, content: '保留记录' }], total: 1 })
  api.getDiaryStats = async () => ({ total: 1, planRate: 0 })
  await state.loadAll()
  api.getDiaryList = async () => { throw new Error('网络已断开') }
  await state.loadAll()
  assert.equal(state.loadError.value, true)
  assert.equal(state.diaries.value[0].content, '保留记录')
  assert.equal(state.hasEntries.value, true)
  assert.equal(state.planRateText.value, '0%')
})
