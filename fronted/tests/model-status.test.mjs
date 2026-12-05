import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'

const fixture = (name, api) => {
  const source = readFileSync(new URL(`../src/components/${name}.vue`, import.meta.url), 'utf8')
  const code = transformSync(compileScript(parse(source).descriptor, { id: name }).content, { format: 'cjs', target: 'es2022' }).code
  const cleanup = [], mounted = [], module = { exports: {} }
  const dependencies = { vue: { ...vue, onMounted: fn => mounted.push(fn), onUnmounted: fn => cleanup.push(fn) }, '@/api/admin': api, '@/api/frontend': api }
  new Function('require', 'module', 'exports', code)(name => { assert.ok(name in dependencies); return dependencies[name] }, module, module.exports)
  const state = module.exports.default.setup({}, { expose() {} })
  return { state, mount: () => mounted[0](), close: () => cleanup.forEach(fn => fn()) }
}
const response = () => ({
  mode: 'LIVE', title: '实际模型模式', description: '使用配置的模型服务',
  models: [{ state: 'UNCHECKED', name: 'configured-model' }],
  quota: { status: 'NOT_CONNECTED', remainingTokens: null, balance: null, message: '尚未查询' }
})
const pending = () => { let resolve; const promise = new Promise(done => { resolve = done }); return { resolve, promise } }

test('聊天明确显示本地测试来源，实际模式不被误标记为测试', async () => {
  const local = fixture('ChatServiceStatus', { getChatServiceStatus: async () => ({ ...response(), mode: 'LOCAL_TEST', title: '本地测试模式' }) })
  await local.mount()
  assert.equal(local.state.title.value, '本地测试模式')
  assert.equal(local.state.tone.value, 'local-test')
  assert.equal(local.state.compactDescription.value, '固定测试回复，不消耗百炼额度。')
  assert.equal(local.state.description.value, '使用配置的模型服务')
  const live = fixture('ChatServiceStatus', { getChatServiceStatus: async () => response() })
  await live.mount()
  assert.equal(live.state.title.value, '实际模型模式')
  assert.equal(live.state.tone.value, 'neutral')
  assert.equal(live.state.compactDescription.value, '使用配置的模型服务')
})

test('状态加载失败或未知响应不能显示为真实服务，重试可恢复', async () => {
  let value = null
  const chat = fixture('ChatServiceStatus', { getChatServiceStatus: async () => value })
  await chat.mount()
  assert.equal(chat.state.title.value, '暂时无法确认模型模式')
  assert.equal(chat.state.error.value, true)
  assert.match(chat.state.compactDescription.value, /尚未确认/)
  value = response()
  await chat.state.loadStatus()
  assert.equal(chat.state.error.value, false)
  assert.equal(chat.state.title.value, '实际模型模式')
})

test('后台余额未知和 Token 缺失保持未知，有记录的 0 正确显示', async () => {
  const panel = fixture('ModelStatusPanel', { getModelStatus: async () => response() })
  await panel.mount()
  assert.equal(panel.state.remainingTokens.value, '尚未查询')
  assert.equal(panel.state.remainingBalance.value, '尚未查询')
  assert.equal(panel.state.tokens(null), '未提供')
  assert.equal(panel.state.tokens(0), '0')
  panel.state.status.value.mode = 'LOCAL_TEST'
  assert.equal(panel.state.tokens(0), '不消耗真实额度')
  assert.match(panel.state.tokenNote({}), /本地替身/)
})

test('后台刷新失败保留已有数据并允许重试，重复刷新只发出一个请求', async () => {
  let request = async () => response(), count = 0
  const panel = fixture('ModelStatusPanel', { getModelStatus: () => { count++; return request() } })
  await panel.mount()
  request = async () => { throw new Error('网络错误') }
  await panel.state.loadStatus()
  assert.equal(panel.state.error.value, true)
  assert.equal(panel.state.status.value.mode, 'LIVE')
  const slow = pending()
  request = () => slow.promise
  const loading = panel.state.loadStatus()
  await panel.state.loadStatus()
  assert.equal(count, 3)
  slow.resolve(response())
  await loading
  assert.equal(panel.state.error.value, false)
  assert.equal(panel.state.loading.value, false)
})

test('离开页面后迟到的状态响应不会写回已卸载组件', async () => {
  for (const name of ['ChatServiceStatus', 'ModelStatusPanel']) {
    const slow = pending()
    const page = fixture(name, { getChatServiceStatus: () => slow.promise, getModelStatus: () => slow.promise })
    const loading = page.mount()
    page.close()
    slow.resolve(response())
    await loading
    assert.equal(page.state.status.value, null)
  }
})
