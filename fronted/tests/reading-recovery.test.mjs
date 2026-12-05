import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'
import axios from 'axios'

const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const flush = async () => { for (let i = 0; i < 12; i++) await Promise.resolve() }
const storage = () => {
  const values = new Map([['username', 'regression-user']])
  return { getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, value), removeItem: key => values.delete(key) }
}
const codeCache = new Map()
const component = (name, api = {}, options = {}) => {
  if (!codeCache.has(name)) {
    const source = readFileSync(new URL(`../src/views/${name}.vue`, import.meta.url), 'utf8')
    codeCache.set(name, transformSync(compileScript(parse(source).descriptor, { id: name }).content, { format: 'cjs', target: 'es2022' }).code)
  }
  const saved = options.saved || storage(), routes = [], notices = [], cleanup = []
  globalThis.sessionStorage = saved
  const route = vue.reactive({ params: { id: 'A' }, fullPath: '/knowledge/A' })
  let leaveGuard
  const dependencies = {
    vue: { ...vue, onMounted() {}, onUnmounted: fn => cleanup.push(fn), onBeforeUnmount: fn => cleanup.push(fn) },
    'vue-router': { useRoute: () => route, useRouter: () => ({ push: to => routes.push(to) }), onBeforeRouteLeave: fn => { leaveGuard = fn } },
    'element-plus': {
      ElMessage: Object.fromEntries(['error', 'warning', 'success'].map(type => [type, message => notices.push({ type, message })])),
      ElMessageBox: { confirm: options.confirm || (async () => {}) }
    },
    '@element-plus/icons-vue': {}, '@/utils/charts': {}, '@/utils/charts/dashboard': {}, '@/utils/charts/diary': {}, '@/utils/charts/assessment': {}, '@/utils/charts/sim-trade': {}, dompurify: { sanitize: value => value }, '@/components/MarkdownRenderer.vue': {},
    '@/stores/suitability': { useSuitabilityStore: () => ({ load: options.loadSuitability || (async () => {}) }) },
    '@/api/frontend': { getRecommendList: async () => ({ records: [] }), checkFavorite: async () => ({ favorited: false }),
      getAssessmentLatest: async () => null, getAssessmentHistory: async () => ({ records: [] }),
      getDiaryList: async () => ({ records: [], total: 0 }), getDiaryStats: async () => ({}), getDiaryPending: async () => [], ...api }
  }
  const module = { exports: {} }
  new Function('require', 'module', 'exports', 'console', 'window', codeCache.get(name))(key => {
    assert.ok(key in dependencies, '未知依赖：' + key)
    return dependencies[key]
  }, module, module.exports, { error() {} }, { addEventListener() {}, removeEventListener() {} })
  const scope = vue.effectScope()
  const state = scope.run(() => module.exports.default.setup({}, { expose() {} }))
  return { state, saved, route, routes, notices, leave: () => leaveGuard(), close: () => { cleanup.forEach(fn => fn()); scope.stop() } }
}

test('文章路由 A→B→A 正确加载新 ID，迟到成功和失败都不能覆盖当前正文', async () => {
  const late = deferred(), calls = []
  const fixture = component('ArticleDetailView', { getKnowledgeDetail: id => {
    calls.push(id)
    return calls.length === 1 ? late.promise : Promise.resolve({ id, content: id })
  } })
  fixture.route.params.id = 'B'
  await flush()
  assert.equal(fixture.state.article.value.id, 'B')
  fixture.route.params.id = 'A'
  await flush()
  late.resolve({ id: 'A', content: '旧正文' })
  await flush()
  assert.deepEqual(calls, ['A', 'B', 'A'])
  assert.equal(fixture.state.article.value.content, 'A')
  assert.equal(fixture.state.loading.value, false)
  fixture.close()
})

test('文章旧请求失败和离开页面后的成功不会覆盖当前状态', async () => {
  const late = deferred()
  const fixture = component('ArticleDetailView', { getKnowledgeDetail: id => id === 'A' ? late.promise : Promise.resolve({ id }) })
  fixture.route.params.id = 'B'
  await flush()
  late.reject(new Error('旧请求失败'))
  await flush()
  assert.equal(fixture.state.article.value.id, 'B')
  assert.equal(fixture.state.loadError.value, null)
  const afterLeave = deferred()
  const second = component('ArticleDetailView', { getKnowledgeDetail: () => afterLeave.promise })
  second.close()
  afterLeave.resolve({ id: 'A' })
  await flush()
  assert.deepEqual(second.state.article.value, {})
  fixture.close()
})

test('收藏状态和推荐文章迟到不污染新文章，正文不等待辅助请求', async () => {
  const favorite = deferred(), recommended = deferred(), saved = storage()
  saved.setItem('token', 'fixture-token')
  const fixture = component('ArticleDetailView', { getKnowledgeDetail: async id => ({ id, category: id }),
    checkFavorite: id => id === 'A' ? favorite.promise : Promise.resolve({ favorited: false }),
    getRecommendList: params => params.category === 'A' ? recommended.promise : Promise.resolve({ records: [{ id: 'new-rec' }] })
  }, { saved })
  await flush()
  assert.equal(fixture.state.loading.value, false)
  fixture.route.params.id = 'B'
  await flush()
  favorite.resolve({ favorited: true })
  recommended.resolve({ records: [{ id: 'old-rec' }] })
  await flush()
  assert.equal(fixture.state.favorited.value, false)
  assert.equal(fixture.state.recommendList.value[0].id, 'new-rec')
  fixture.close()
})

test('文章网络错误可重试，404 与鉴权失败分别显示，登录保留原地址', async () => {
  let failure = new Error('网络失败')
  const fixture = component('ArticleDetailView', { getKnowledgeDetail: async () => { if (failure) throw failure; return { id: 'A' } } })
  await flush()
  assert.equal(fixture.state.loading.value, false)
  assert.equal(fixture.state.loadError.value.title, '文章加载失败')
  failure = null
  await fixture.state.loadArticle()
  assert.equal(fixture.state.loadError.value, null)
  failure = { response: { status: 404 } }
  await fixture.state.loadArticle()
  assert.equal(fixture.state.loadError.value.retryable, false)
  assert.match(fixture.state.loadError.value.title, /不存在/)
  failure = { response: { status: 401 } }
  fixture.saved.setItem('token', 'expired')
  await fixture.state.loadArticle()
  fixture.state.loginToRead()
  assert.equal(fixture.saved.getItem('redirect'), '/knowledge/A')
  assert.equal(fixture.saved.getItem('token'), null)
  assert.deepEqual(fixture.routes, ['/auth/login'])
  assert.deepEqual(fixture.notices, [])
  fixture.close()
})

test('收藏失败保留原列表和总数，重试成功后再切换页码', async () => {
  let fail = false
  const fixture = component('FavoritesView', { getFavoriteList: async params => {
    if (fail) throw new Error('断网')
    return { records: [{ id: params.pageNum }], total: 21 }
  } })
  await fixture.state.loadFavorites()
  fail = true
  await fixture.state.changePage(2)
  assert.equal(fixture.state.loadError.value.needsLogin, false)
  assert.equal(fixture.state.favorites.value[0].id, 1)
  assert.equal(fixture.state.total.value, 21)
  assert.equal(fixture.state.pageNum.value, 1)
  assert.equal(fixture.state.requestedPage.value, 2)
  fail = false
  await fixture.state.loadFavorites(fixture.state.requestedPage.value)
  assert.equal(fixture.state.pageNum.value, 2)
  assert.equal(fixture.state.loadError.value, null)
  fixture.close()
})

test('收藏快速翻页丢弃旧响应，末页取消后回到仍有记录的页面', async () => {
  const late = deferred()
  const fixture = component('FavoritesView', { getFavoriteList: params => {
    if (params.pageNum === 1) return late.promise
    return Promise.resolve({ records: params.pageNum === 2 ? [{ id: 2 }] : [], total: 11 })
  } })
  const old = fixture.state.loadFavorites(1)
  await fixture.state.loadFavorites(3)
  assert.equal(fixture.state.pageNum.value, 2)
  late.reject(new Error('旧请求失败'))
  await old
  assert.equal(fixture.state.loadError.value, null)
  assert.equal(fixture.state.favorites.value[0].id, 2)
  assert.equal(fixture.state.loading.value, false)
  fixture.close()
})

const questions = () => [1, 2, 3].map(id => ({ id, text: '问题' + id, dimension: '测试维度', options: [{ value: 1, label: '选项一' }, { value: 2, label: '选项二' }] }))
const startAssessment = async (api = {}, options = {}) => {
  const fixture = component('RiskAssessmentView', { getAssessmentQuestions: async () => questions(), ...api }, options)
  await fixture.state.loadQuestions()
  return fixture
}

test('题库请求失败与空题库均可重试，不再显示零题开始页', async () => {
  let result = 'error'
  const fixture = await startAssessment({ getAssessmentQuestions: async () => {
    if (result === 'error') throw new Error('网络错误')
    return result === 'empty' ? [] : questions()
  } })
  assert.equal(fixture.state.questionsLoading.value, false)
  assert.match(fixture.state.questionsError.value, /加载失败/)
  fixture.state.agreed.value = true
  fixture.state.startQuiz()
  assert.equal(fixture.state.stage.value, 'intro')
  result = 'empty'
  await fixture.state.loadQuestions()
  assert.match(fixture.state.questionsError.value, /暂不可用/)
  result = 'ok'
  await fixture.state.loadQuestions()
  fixture.state.startQuiz()
  assert.equal(fixture.state.stage.value, 'quiz')
  fixture.close()
})

test('测评刷新后恢复已答题和题号，但须重新确认风险揭示书', async () => {
  const saved = storage()
  const first = await startAssessment({}, { saved })
  first.state.agreed.value = true
  first.state.startQuiz()
  first.state.pick(2)
  first.state.goTo(1)
  first.close()
  const second = await startAssessment({}, { saved })
  assert.equal(second.state.agreed.value, false)
  assert.deepEqual(second.state.draftProgress.value.answers, [2, null, null])
  second.state.startQuiz()
  assert.equal(second.state.stage.value, 'intro')
  second.state.agreed.value = true
  second.state.startQuiz()
  assert.equal(second.state.current.value, 1)
  assert.deepEqual(second.state.answers.value, [2, null, null])
  second.close()
})

test('题目变化、过期和非法答案会清除暂存，其他账号不能恢复', async () => {
  const saved = storage()
  const seed = await startAssessment({}, { saved })
  seed.state.agreed.value = true
  seed.state.startQuiz()
  seed.state.pick(1)
  seed.close()
  const key = 'assessment-progress:regression-user'
  const raw = saved.getItem(key)
  for (const alter of [
    draft => { draft.savedAt = Date.now() - 86400001 },
    draft => { draft.answers[0] = 999 },
    draft => { draft.signature = '旧题库' }
  ]) {
    const draft = JSON.parse(raw); alter(draft); saved.setItem(key, JSON.stringify(draft))
    const fixture = await startAssessment({}, { saved })
    assert.equal(fixture.state.draftProgress.value, null)
    assert.equal(saved.getItem(key), null)
    fixture.close()
  }
  saved.setItem(key, raw)
  saved.setItem('username', 'other-user')
  const other = await startAssessment({}, { saved })
  assert.equal(other.state.draftProgress.value, null)
  assert.equal(saved.getItem(key), raw)
  other.close()
})

test('测评提交失败保留暂存，成功才清除；画像刷新失败不影响报告', async () => {
  let fail = true
  const fixture = await startAssessment({ submitAssessment: async () => { if (fail) throw new Error('提交失败'); return { level: '稳健型' } } },
    { loadSuitability: async () => { throw new Error('画像刷新失败') } })
  fixture.state.agreed.value = true
  fixture.state.startQuiz()
  fixture.state.answers.value = [1, 1, 1]
  await fixture.state.submit()
  assert.equal(fixture.state.stage.value, 'quiz')
  assert.ok(fixture.saved.getItem(fixture.state.draftKey))
  fail = false
  await fixture.state.submit()
  assert.equal(fixture.state.stage.value, 'result')
  assert.equal(fixture.saved.getItem(fixture.state.draftKey), null)
  fixture.close()
})

test('禁用浏览器存储时仍可测评，页面显示无法暂存的说明', async () => {
  const saved = storage()
  saved.setItem = () => { throw new Error('存储被禁用') }
  const fixture = await startAssessment({}, { saved })
  fixture.state.agreed.value = true
  fixture.state.startQuiz()
  fixture.state.pick(1)
  assert.equal(fixture.state.draftStorageUnavailable.value, true)
  assert.equal(fixture.state.answers.value[0], 1)
  fixture.close()
})

test('日记取消关闭和路由离开均保留修改，确认放弃才关闭', async () => {
  let discard = false, confirmations = 0
  const fixture = component('DiaryView', {}, { confirm: async () => { confirmations++; if (!discard) throw 'cancel' } })
  fixture.state.openCreate()
  await fixture.state.closeEditor()
  assert.equal(confirmations, 0)
  fixture.state.openCreate()
  fixture.state.form.value.content = '尚未保存的想法'
  await fixture.state.closeEditor()
  assert.equal(fixture.state.drawer.value, true)
  assert.equal(fixture.state.form.value.content, '尚未保存的想法')
  assert.equal(await fixture.leave(), false)
  discard = true
  let closed = false
  await fixture.state.beforeEditorClose(() => { closed = true })
  assert.equal(closed, true)
  fixture.close()
})

test('未改动日记无需确认，刷新有修改时才提示，保存期间不能关闭', async () => {
  const save = deferred()
  const fixture = component('DiaryView', { updateDiary: () => save.promise })
  fixture.state.openEdit({ id: 1, content: '原内容' })
  assert.equal(fixture.state.hasUnsavedChanges.value, false)
  fixture.state.onBeforeUnload({ preventDefault: () => assert.fail('无改动不应阻止刷新') })
  fixture.state.form.value.content = '修改后的内容'
  let prevented = false
  fixture.state.onBeforeUnload({ preventDefault: () => { prevented = true } })
  assert.equal(prevented, true)
  const saving = fixture.state.save()
  await fixture.state.closeEditor()
  assert.equal(fixture.state.drawer.value, true)
  save.resolve({ success: true })
  await saving
  assert.equal(fixture.state.drawer.value, false)
  assert.equal(fixture.state.hasUnsavedChanges.value, false)
  fixture.close()
})

test('页内错误提示可静默请求，保留业务错误状态供页面分类', async () => {
  const module = { exports: {} }, notices = []
  const code = transformSync(readFileSync(new URL('../src/utils/request.js', import.meta.url), 'utf8'), { format: 'cjs' }).code
  new Function('require', 'module', 'exports', code)(key => {
    if (key === 'axios') return axios
    if (key === 'element-plus') return { ElMessage: { error: message => notices.push(message) } }
    if (key === '@/router') return {}
    throw new Error('未知依赖：' + key)
  }, module, module.exports)
  globalThis.sessionStorage = storage()
  const client = module.exports.default
  client.defaults.adapter = async config => ({ status: 200, statusText: 'OK', config, headers: {}, data: { code: 503, message: '题库暂不可用' } })
  await assert.rejects(client.get('/user/assessment/questions', { silentError: true }), error => error.response.status === 503)
  assert.deepEqual(notices, [])
  await assert.rejects(client.get('/user/assessment/questions'))
  assert.deepEqual(notices, ['题库暂不可用'])
  const browser = storage(); browser.setItem('token', 'existing-session')
  globalThis.sessionStorage = browser
  client.defaults.adapter = async config => ({ status: 401, statusText: 'Unauthorized', config, headers: {}, data: { code: 401, message: '登录已失效' } })
  await assert.rejects(client.get('/user/assessment/questions', { silentError: true }), error => error.response.status === 401)
  assert.equal(browser.getItem('token'), 'existing-session')
  assert.equal(browser.getItem('username'), 'regression-user')
  assert.deepEqual(notices, ['题库暂不可用'])
})
