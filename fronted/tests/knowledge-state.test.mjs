import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'

const source = readFileSync(new URL('../src/views/KnowledgeView.vue', import.meta.url), 'utf8')
const compiled = transformSync(compileScript(parse(source).descriptor, { id: 'knowledge-state' }).content,
  { format: 'cjs', target: 'es2022' }).code
const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const knowledge = (overrides = {}, query = {}) => {
  const calls = [], routes = [], saved = new Map(), unmount = []
  const api = {
    getKnowledgeList: async (params, config) => { calls.push({ params, config }); return { records: [], total: 0 } },
    getArticleCategories: async () => [],
    ...overrides
  }
  const dependencies = {
    vue: { ...vue, onMounted() {}, onBeforeUnmount: fn => unmount.push(fn), watch() {} },
    'vue-router': { useRouter: () => ({ currentRoute: { value: { query, fullPath: '/knowledge?keyword=基金' } }, push: route => routes.push(route) }) },
    '@/api/frontend': api, '@element-plus/icons-vue': {}, '@/components/LearningPath.vue': {}
  }
  globalThis.sessionStorage = { getItem: key => saved.get(key) ?? null, setItem: (key, value) => saved.set(key, value), removeItem: key => saved.delete(key) }
  const module = { exports: {} }
  new Function('require', 'module', 'exports', 'console', compiled)(name => {
    assert.ok(name in dependencies, '未知依赖：' + name)
    return dependencies[name]
  }, module, module.exports, { error() {} })
  const state = module.exports.default.setup({}, { expose() {} })
  return { state, calls, routes, saved, unmount: () => unmount.forEach(fn => fn()) }
}

test('知识库加载期间不当成空结果，成功后才更新文章与搜索词', async () => {
  const pending = deferred()
  const { state } = knowledge({ getKnowledgeList: () => pending.promise })
  state.searchKeyword.value = '基金'
  const loading = state.loadArticles()
  assert.equal(state.loading.value, true)
  assert.equal(state.loadError.value, null)
  pending.resolve({ records: [{ id: 1, title: '基金基础' }], total: 1 })
  await loading
  assert.equal(state.loading.value, false)
  assert.equal(state.appliedKeyword.value, '基金')
  state.searchKeyword.value = '尚未提交的新词'
  assert.equal(state.highlight('基金基础'), '<mark>基金</mark>基础')
})

test('游客鉴权失败显示登录态，登录入口保留原阅读位置', async () => {
  const { state, routes, saved } = knowledge({ getKnowledgeList: async () => { throw { response: { status: 403 } } } })
  await state.loadArticles()
  assert.equal(state.loading.value, false)
  assert.equal(state.loadError.value.needsLogin, true)
  state.loginToRead()
  assert.equal(saved.get('redirect'), '/knowledge?keyword=基金')
  assert.deepEqual(routes, ['/auth/login'])
})

test('网络失败后可重试，不把失败呈现为暂无文章', async () => {
  let fail = true
  const { state } = knowledge({ getKnowledgeList: async () => {
    if (fail) throw new Error('网络断开')
    return { records: [], total: 0 }
  } })
  await state.loadArticles()
  assert.equal(state.loadError.value.title, '文章加载失败')
  assert.equal(state.loadError.value.needsLogin, false)
  fail = false
  await state.loadArticles()
  assert.equal(state.loadError.value, null)
  assert.equal(state.articles.value.length, 0)
  assert.match(state.emptyText.value, /暂无文章/)
})

test('登录失效可重新登录，已登录的403不会被当成网络失败', async () => {
  const { state, saved } = knowledge({ getKnowledgeList: async () => { throw { response: { status: 401 } } } })
  saved.set('token', 'expired')
  saved.set('userInfo', '{}')
  await state.loadArticles()
  assert.equal(state.loadError.value.needsLogin, true)
  state.loginToRead()
  assert.equal(saved.has('token'), false)
  assert.equal(saved.has('userInfo'), false)
  const denied = knowledge({ getKnowledgeList: async () => { throw { response: { status: 403 } } } })
  denied.saved.set('token', 'current')
  await denied.state.loadArticles()
  assert.equal(denied.state.loadError.value.needsLogin, false)
  assert.equal(denied.state.loadError.value.title, '暂时无法访问这些文章')
})

test('知识库快速切换筛选时丢弃迟到成功与失败', async () => {
  const old = deferred()
  const { state } = knowledge({ getKnowledgeList: params => params.keyword === '旧词'
    ? old.promise : Promise.resolve({ records: [{ title: '新结果' }], total: 1 }) })
  state.searchKeyword.value = '旧词'
  const first = state.loadArticles()
  state.searchKeyword.value = '新词'
  await state.loadArticles()
  old.reject(new Error('旧请求失败'))
  await first
  assert.equal(state.articles.value[0].title, '新结果')
  assert.equal(state.appliedKeyword.value, '新词')
  assert.equal(state.loadError.value, null)
  assert.equal(state.loading.value, false)
})

test('分类与热门加载失败不阻断文章，公开请求静默交给页面反馈', async () => {
  const { state, calls } = knowledge({ getArticleCategories: async () => { throw new Error('分类失败') } })
  await state.reloadKnowledge()
  assert.equal(state.categoriesError.value, true)
  assert.equal(state.loadError.value, null)
  assert.equal(state.loading.value, false)
  assert.equal(calls.length, 2)
  assert.ok(calls.every(call => call.config.silentError === true))
})
