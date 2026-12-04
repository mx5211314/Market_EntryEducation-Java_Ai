import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'

const source = readFileSync(new URL('../src/components/LearningPath.vue', import.meta.url), 'utf8')
const compiled = transformSync(compileScript(parse(source).descriptor, { id: 'learning-path' }).content,
  { format: 'cjs', target: 'es2022' }).code
const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const learningPath = getKnowledgeList => {
  const events = [], cleanup = [], calls = []
  const dependencies = {
    vue: { ...vue, onMounted() {}, onBeforeUnmount: fn => cleanup.push(fn) },
    '@/api/frontend': { getKnowledgeList: (params, config) => { calls.push({ params, config }); return getKnowledgeList(params) } },
    '@element-plus/icons-vue': {}
  }
  const module = { exports: {} }
  new Function('require', 'module', 'exports', compiled)(name => {
    assert.ok(name in dependencies, '未知依赖：' + name)
    return dependencies[name]
  }, module, module.exports)
  const state = module.exports.default.setup({}, { expose() {}, emit: (...event) => events.push(event) })
  return { state, events, calls, close: () => cleanup.forEach(fn => fn()) }
}

test('路线优先真实入门文章，主入口指向第一篇，不使用虚构文章 ID', async () => {
  const fixture = learningPath(async ({ keyword }) => ({ records: [
    { id: 'latest-' + keyword, title: '进阶专题' }, { id: 'basic-' + keyword, title: keyword + '入门' }
  ] }))
  await fixture.state.loadArticles()
  assert.equal(fixture.state.loading.value, false)
  assert.equal(fixture.state.hasError.value, false)
  assert.equal(fixture.state.steps.value[0].article.id, 'basic-股票')
  assert.deepEqual(fixture.events, [['start-change', '/knowledge/basic-%E8%82%A1%E7%A5%A8']])
  assert.equal(fixture.calls.length, 3)
  assert.ok(fixture.calls.every(call => call.config.silentError === true))
})

test('某一主题失败不阻塞其他主题，失败入口保留关键词，重试后恢复文章', async () => {
  let fail = true
  const fixture = learningPath(async ({ keyword }) => {
    if (keyword === '风险' && fail) throw new Error('网络失败')
    return { records: [{ id: keyword, title: keyword + '基础' }] }
  })
  await fixture.state.loadArticles()
  assert.equal(fixture.state.hasError.value, true)
  assert.equal(fixture.state.steps.value[2].article.id, '交易')
  assert.deepEqual(fixture.state.destination(fixture.state.steps.value[1]), { path: '/knowledge', query: { keyword: '风险' } })
  fail = false
  await fixture.state.loadArticles()
  assert.equal(fixture.state.hasError.value, false)
  assert.equal(fixture.state.steps.value[1].article.id, '风险')
})

test('没有有效文章时仍能按主题浏览，开始学习打开入门路线', async () => {
  const fixture = learningPath(async () => ({ records: [{ title: '缺少 ID' }, { id: 1, title: '  ' }] }))
  await fixture.state.loadArticles()
  assert.equal(fixture.state.hasArticles.value, false)
  assert.deepEqual(fixture.events, [['start-change', { path: '/knowledge', query: { guide: 'beginner' } }]])
  assert.deepEqual(fixture.state.destination(fixture.state.steps.value[0]), { path: '/knowledge', query: { keyword: '股票' } })
})

test('重复重试与离开页面后，迟到请求不能覆盖路线或继续通知首页', async () => {
  const old = deferred()
  let calls = 0
  const fixture = learningPath(async ({ keyword }) => {
    if (++calls <= 3) return old.promise
    return { records: [{ id: keyword, title: keyword + '基础' }] }
  })
  const first = fixture.state.loadArticles()
  await fixture.state.loadArticles()
  old.resolve({ records: [{ id: 'old', title: '旧基础' }] })
  await first
  assert.equal(fixture.state.steps.value[0].article.id, '股票')
  assert.equal(fixture.events.length, 1)
  const afterLeave = deferred()
  const second = learningPath(() => afterLeave.promise)
  const pending = second.state.loadArticles()
  second.close()
  afterLeave.resolve({ records: [{ id: 'late', title: '迟到文章' }] })
  await pending
  assert.equal(second.state.steps.value[0].article, null)
  assert.deepEqual(second.events, [])
})

