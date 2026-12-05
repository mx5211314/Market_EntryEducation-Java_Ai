import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'
import axios from 'axios'
import { createChatStreamParser } from '../src/utils/chatStream.js'

const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const flush = async () => { for (let i = 0; i < 8; i++) await Promise.resolve() }
const session = sessionId => ({ sessionId, title: sessionId, status: 'ACTIVE' })
const message = content => [{ id: content, role: 'assistant', content }]

const source = readFileSync(new URL('../src/views/ChatView.vue', import.meta.url), 'utf8')
const compiled = transformSync(compileScript(parse(source).descriptor, { id: 'chat-race-regression' }).content,
  { format: 'cjs', target: 'es2022' }).code

const chat = (overrides = {}) => {
  const notices = []
  const unmount = []
  const api = {
    getSessionDetail: async id => message(id),
    getSessionEmotion: async id => ({ primaryEmotion: id }),
    getSessionList: async () => [session('A'), session('B')],
    analyzeSession: async () => ({}),
    ...overrides,
  }
  const dependencies = {
    vue: { ...vue, onMounted() {}, onUnmounted: fn => unmount.push(fn) },
    'vue-router': { useRoute: () => ({ query: {} }) },
    'element-plus': { ElMessage: { error: text => notices.push(text) }, ElMessageBox: {} },
    '@element-plus/icons-vue': {}, '@/api/frontend': api,
    '@/components/MarkdownRenderer.vue': {}, '@/components/ChatServiceStatus.vue': {}, '@/utils/chatStream': { createChatStreamParser },
  }
  const module = { exports: {} }
  new Function('require', 'module', 'exports', compiled)(name => {
    assert.ok(name in dependencies, '未知依赖：' + name)
    return dependencies[name]
  }, module, module.exports)
  const state = module.exports.default.setup({}, { expose() {} })
  return { state, notices, unmount: () => unmount.forEach(fn => fn()) }
}

test('快速 A→B 切换时丢弃 A 的迟到消息', async () => {
  const old = deferred()
  const { state } = chat({ getSessionDetail: id => id === 'A' ? old.promise : Promise.resolve(message('B 正文')) })
  const a = state.switchSession(session('A'))
  assert.equal(state.isLoadingMessages.value, true)
  await state.switchSession(session('B'))
  old.resolve(message('A 迟到正文'))
  await a
  assert.equal(state.currentSession.value.sessionId, 'B')
  assert.equal(state.messages.value[0].content, 'B 正文')
  assert.equal(state.currentEmotion.value.primaryEmotion, 'B')
  assert.equal(state.isLoadingMessages.value, false)
})

test('示例问题只填入输入框，由用户确认后发送', async () => {
  let sends = 0
  const { state } = chat({ sendMessageStream: () => { sends++ } })
  state.createNewSession()
  assert.equal(state.showStarters.value, true)
  assert.equal(state.conversationMessages.value.length, 0)
  await state.useStarter('股票和基金有什么区别？')
  assert.equal(state.inputText.value, '股票和基金有什么区别？')
  assert.equal(state.messages.value.length, 1)
  assert.equal(sends, 0)
})

test('欢迎区兼容旧会话欢迎语，用户发送相同文字仍正常显示', async () => {
  const { state } = chat()
  state.createNewSession()
  const greeting = state.messages.value[0].content
  await state.switchSession(session('A'))
  state.messages.value = [
    { id: 1, role: 'assistant', content: greeting },
    { id: 2, role: 'user', content: greeting },
    { id: 3, role: 'assistant', content: '实际回复' },
  ]
  assert.equal(state.showStarters.value, false)
  assert.deepEqual(state.conversationMessages.value.map(item => item.id), [2, 3])
})

test('中文输入法确认候选词时不会发送消息', async () => {
  let sends = 0
  const { state } = chat({ sendMessageStream: () => { sends++ } })
  state.createNewSession()
  state.inputText.value = '正在输入中文'
  state.handleKeyDown({ key: 'Enter', isComposing: true, preventDefault: () => assert.fail('不应拦截输入法') })
  await flush()
  assert.equal(sends, 0)
  assert.equal(state.inputText.value, '正在输入中文')
  assert.equal(state.isAiTyping.value, false)
})

test('停止等待后中止旧请求，迟到正文不能覆盖当前消息', async () => {
  const old = deferred()
  let signal
  let canceled = false
  let analyses = 0
  const { state, notices } = chat({
    sendMessageStream: (data, options) => { signal = options.signal; return old.promise },
    analyzeSession: async () => { analyses++ }
  })
  await state.switchSession(session('A'))
  state.inputText.value = '待停止的问题'
  const sending = state.sendMessage()
  await flush()
  state.stopReply()
  assert.equal(signal.aborted, true)
  assert.equal(state.isAiTyping.value, false)
  assert.equal(state.messages.value.at(-1).content, '已停止等待本次回复。')
  old.resolve({ body: { cancel: async () => { canceled = true } } })
  await sending
  assert.equal(canceled, true)
  assert.equal(analyses, 0)
  assert.deepEqual(notices, [])
})

test('停止后可以再次提问，旧请求结束不清除新请求的状态', async () => {
  const old = deferred(), next = deferred()
  let requests = 0
  const { state } = chat({ sendMessageStream: () => ++requests === 1 ? old.promise : next.promise })
  await state.switchSession(session('A'))
  state.inputText.value = '第一个问题'
  const firstSend = state.sendMessage()
  await flush()
  state.stopReply()
  state.inputText.value = '第二个问题'
  const secondSend = state.sendMessage()
  await flush()
  old.reject(new Error('已中止'))
  await firstSend
  assert.equal(state.isAiTyping.value, true)
  next.resolve(new Response('data:{"content":"第二个回答"}\n\nevent:done\ndata:{}\n\n', {
    headers: { 'content-type': 'text/event-stream' }
  }))
  await secondSend
  assert.equal(state.messages.value.at(-1).content, '第二个回答')
  assert.equal(state.isAiTyping.value, false)
})

test('流式请求失败时保留草稿、启用输入后恢复焦点并显示可重试错误', async () => {
  const { state, notices } = chat({ sendMessageStream: async () => { throw new Error('网络不可用') } })
  await state.switchSession(session('A'))
  let focused = false
  state.inputElement.value = {
    style: {}, scrollHeight: 48,
    get disabled() { return state.isAiTyping.value },
    focus() { assert.equal(this.disabled, false, '禁用状态下无法恢复焦点'); focused = true },
  }
  state.inputText.value = '请解释基金风险'
  await state.sendMessage()
  assert.equal(state.inputText.value, '请解释基金风险')
  assert.equal(state.messages.value.at(-1).content, '网络不可用')
  assert.deepEqual(notices, ['发送消息失败'])
  assert.equal(state.isAiTyping.value, false)
  assert.equal(focused, true)
  assert.equal(state.inputHeight.value, 48)
})

test('临时会话创建失败时保留输入草稿', async () => {
  const { state, notices } = chat({ startSession: async () => { throw new Error('服务不可用') } })
  state.createNewSession()
  state.inputText.value = '如何识别投资骗局'
  await state.sendMessage()
  assert.equal(state.inputText.value, '如何识别投资骗局')
  assert.equal(state.isAiTyping.value, false)
  assert.deepEqual(notices, ['创建会话失败'])
})

test('游标分页加载更早消息时保留滚动位置并去重', async () => {
  const calls = []
  const { state } = chat({ getSessionDetail: async (id, params) => {
    calls.push({ id, params })
    return params?.beforeId
      ? { records: [{ id: 1, role: 'user', content: '最早' }, { id: 3, role: 'assistant', content: '重复' }], hasMore: false, nextBeforeId: null }
      : { records: [{ id: 3, role: 'assistant', content: '较早' }, { id: 4, role: 'user', content: '最新' }], hasMore: true, nextBeforeId: 3 }
  } })
  await state.switchSession(session('A'))
  const element = { scrollTop: 25, get scrollHeight() { return state.messages.value.length * 100 } }
  state.messagesContainer.value = element
  await state.loadOlderMessages()
  assert.deepEqual(state.messages.value.map(msg => msg.id), [1, 3, 4])
  assert.equal(state.messages.value[1].content, '较早')
  assert.equal(element.scrollTop, 125)
  assert.equal(state.hasMoreMessages.value, false)
  assert.equal(state.isLoadingOlder.value, false)
  assert.deepEqual(calls[1], { id: 'A', params: { beforeId: 3 } })
})

test('历史分页迟到或失败不会覆盖切换后的会话，失败后可重试', async () => {
  const old = deferred()
  let rejectPage = true
  const { state, notices } = chat({ getSessionDetail: async (id, params) => {
    if (params?.beforeId && id === 'A') return old.promise
    if (params?.beforeId && rejectPage) throw new Error('网络失败')
    return { records: [{ id: 20, content: id }], hasMore: true, nextBeforeId: 20 }
  } })
  await state.switchSession(session('A'))
  const loading = state.loadOlderMessages()
  await state.switchSession(session('B'))
  old.resolve({ records: [{ id: 1, content: 'A 迟到' }], hasMore: false })
  await loading
  assert.equal(state.messages.value[0].content, 'B')
  assert.equal(state.hasMoreMessages.value, true)
  await state.loadOlderMessages()
  assert.equal(state.messages.value[0].content, 'B')
  assert.equal(state.hasMoreMessages.value, true)
  assert.equal(state.isLoadingOlder.value, false)
  assert.deepEqual(notices, ['加载历史消息失败，请重试'])
  rejectPage = false
  await state.loadOlderMessages()
  assert.equal(state.messages.value.length, 1)
})

test('A→B→A 切回相同 ID 时仍丢弃第一次 A 的响应', async () => {
  const first = deferred()
  let aCalls = 0
  const { state } = chat({ getSessionDetail: id => id === 'A' && ++aCalls === 1
    ? first.promise : Promise.resolve(message('最新 ' + id)) })
  const old = state.switchSession(session('A'))
  await state.switchSession(session('B'))
  await state.switchSession(session('A'))
  first.resolve(message('第一次 A'))
  await old
  assert.equal(state.messages.value[0].content, '最新 A')
})

test('消息请求失败迟到时不清空当前会话正文', async () => {
  const old = deferred()
  const { state } = chat({ getSessionDetail: id => id === 'A' ? old.promise : Promise.resolve(message('B')) })
  const a = state.switchSession(session('A'))
  await state.switchSession(session('B'))
  old.reject(new Error('A 失败'))
  await a
  assert.equal(state.messages.value[0].content, 'B')
})

test('切换后立即清空旧情绪，迟到的情绪请求不能覆盖新会话', async () => {
  const old = deferred()
  const { state } = chat({ getSessionEmotion: id => id === 'A' ? old.promise : Promise.resolve({ primaryEmotion: 'B 情绪' }) })
  await state.switchSession(session('A'))
  state.currentEmotion.value = { primaryEmotion: 'A 旧情绪' }
  const b = state.switchSession(session('B'))
  assert.equal(state.currentEmotion.value.primaryEmotion, '')
  await b
  old.resolve({ primaryEmotion: 'A 迟到情绪' })
  await flush()
  assert.equal(state.currentEmotion.value.primaryEmotion, 'B 情绪')
})

test('新建会话和离开页面都会使已有加载请求失效', async () => {
  const old = deferred()
  const { state, unmount } = chat({ getSessionDetail: () => old.promise })
  const loading = state.switchSession(session('A'))
  state.createNewSession()
  old.resolve(message('A 迟到消息'))
  await loading
  assert.ok(state.currentSession.value.sessionId.startsWith('temp_'))
  assert.notEqual(state.messages.value[0].content, 'A 迟到消息')
  assert.equal(state.currentEmotion.value.primaryEmotion, '')
  unmount()
  const afterUnmount = deferred()
  const leaving = chat({ getSessionDetail: () => afterUnmount.promise })
  const pending = leaving.state.switchSession(session('A'))
  leaving.unmount()
  afterUnmount.resolve(message('离开后的消息'))
  await pending
  assert.deepEqual(leaving.state.messages.value, [])
  assert.equal(leaving.state.isLoadingMessages.value, false)
})

test('旧流结束不能清除新流的发送状态，分析只针对所属会话', async () => {
  const a = deferred(), b = deferred()
  const requests = [], analyzed = []
  const { state, notices } = chat({
    sendMessageStream: (data, options) => {
      requests.push({ ...data, signal: options.signal })
      return data.sessionId === 'A' ? a.promise : b.promise
    },
    analyzeSession: async id => analyzed.push(id),
  })
  await state.switchSession(session('A'))
  state.inputText.value = 'A 的问题'
  const sendingA = state.sendMessage()
  await flush()
  assert.equal(requests[0].sessionId, 'A')
  await state.switchSession(session('B'))
  assert.equal(requests[0].signal.aborted, true)
  state.inputText.value = 'B 的问题'
  const sendingB = state.sendMessage()
  await flush()
  a.reject(new Error('A 连接已关闭'))
  await sendingA
  assert.equal(state.isAiTyping.value, true)
  assert.deepEqual(notices, [])
  b.resolve(new Response('data:{"content":"B 的回答"}\n\nevent:done\ndata:{}\n\n', {
    headers: { 'content-type': 'text/event-stream' }
  }))
  await sendingB
  assert.equal(state.isAiTyping.value, false)
  assert.equal(state.messages.value.at(-1).content, 'B 的回答')
  assert.deepEqual(analyzed, ['B'])
})

test('临时会话创建响应迟到时不切走用户当前选择', async () => {
  const created = deferred()
  let sent = 0
  const { state } = chat({ startSession: () => created.promise, sendMessageStream: async () => { sent++ } })
  state.createNewSession()
  state.inputText.value = '创建时的问题'
  const sending = state.sendMessage()
  await flush()
  await state.switchSession(session('B'))
  created.resolve({ sessionId: 'created-A' })
  await sending
  assert.equal(state.currentSession.value.sessionId, 'B')
  assert.equal(state.messages.value[0].content, 'B')
  assert.equal(sent, 0)
})

test('读取历史消息时禁止发送，避免消息加载覆盖刚发送的内容', async () => {
  const detail = deferred()
  let sent = 0
  const { state } = chat({ getSessionDetail: () => detail.promise, sendMessageStream: async () => { sent++ } })
  const loading = state.switchSession(session('A'))
  state.inputText.value = '尚在加载时的问题'
  await state.sendMessage()
  assert.equal(sent, 0)
  assert.equal(state.inputText.value, '尚在加载时的问题')
  detail.resolve(message('历史正文'))
  await loading
})

test('旧会话列表刷新返回时不能切走新建的会话', async () => {
  const list = deferred()
  const { state } = chat({ getSessionList: () => list.promise })
  await state.switchSession(session('A'))
  const refreshing = state.refreshSessions()
  await state.switchSession(session('new-B'))
  list.resolve([session('A')])
  await refreshing
  assert.equal(state.currentSession.value.sessionId, 'new-B')
  assert.equal(state.messages.value[0].content, 'new-B')
})

test('初始化列表迟到或失败不能覆盖用户新建会话', async () => {
  for (const fail of [false, true]) {
    const list = deferred()
    const { state } = chat({ getSessionList: () => list.promise })
    const loading = state.loadSessions()
    state.createNewSession()
    const chosen = state.currentSession.value.sessionId
    state.messages.value = message('当前输入上下文')
    if (fail) list.reject(new Error('旧列表失败'))
    else list.resolve([])
    await loading
    assert.equal(state.currentSession.value.sessionId, chosen)
    assert.equal(state.messages.value[0].content, '当前输入上下文')
  }
})

test('公开文章请求实时携带可选令牌，游客请求仍不要求登录', async () => {
  let token = null
  const browserStorage = { getItem: key => key === 'token' ? token : null }
  const requestModule = { exports: {} }
  const requestCode = transformSync(readFileSync(new URL('../src/utils/publicRequest.js', import.meta.url), 'utf8'),
    { format: 'cjs' }).code
  new Function('require', 'module', 'exports', 'sessionStorage', requestCode)(name => {
    if (name === 'axios') return axios
    if (name === 'element-plus') return { ElMessage: { error() {} } }
    throw new Error('未知依赖：' + name)
  }, requestModule, requestModule.exports, browserStorage)
  const publicRequest = requestModule.exports.default
  const sentHeaders = []
  publicRequest.defaults.adapter = async config => {
    sentHeaders.push(config.headers.get('Authorization'))
    assert.equal(config.url, '/user/article/42')
    return { status: 200, statusText: 'OK', config, headers: {}, data: { id: 42 } }
  }
  const apiModule = { exports: {} }
  const apiCode = transformSync(readFileSync(new URL('../src/api/frontend.js', import.meta.url), 'utf8'),
    { format: 'cjs' }).code
  new Function('require', 'module', 'exports', apiCode)(name => {
    if (name === '@/utils/publicRequest') return publicRequest
    if (name === '@/utils/request') return {}
    throw new Error('未知依赖：' + name)
  }, apiModule, apiModule.exports)
  await apiModule.exports.getKnowledgeDetail(42)
  token = 'current-token'
  await apiModule.exports.getKnowledgeDetail(42)
  token = 'renewed-token'
  await apiModule.exports.getKnowledgeDetail(42)
  token = null
  await apiModule.exports.getKnowledgeDetail(42)
  assert.deepEqual(sentHeaders, [undefined, 'Bearer current-token', 'Bearer renewed-token', undefined])
})
