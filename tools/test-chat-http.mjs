import assert from 'node:assert/strict'
import { writeFile } from 'node:fs/promises'
import { createChatStreamParser } from '../fronted/src/utils/chatStream.js'

// 先确认隔离验收数据，再创建临时账号；不允许对普通开发环境直接运行。
const origin = 'http://127.0.0.1:5173'
const report = { startedAt: new Date().toISOString(), origin, environment: 'H2 + local model/vector fixtures', checks: [] }
const jsonRequest = async (path, { token, body, method = body ? 'POST' : 'GET' } = {}) => {
  const response = await fetch(origin + path, {
    method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    ...(body ? { body: JSON.stringify(body) } : {}), signal: AbortSignal.timeout(30_000),
  })
  return { status: response.status, body: await response.json() }
}
const check = async (name, action) => {
  try {
    const detail = await action()
    report.checks.push({ name, passed: true, ...detail })
    console.log('PASS ' + name)
  } catch (error) {
    report.checks.push({ name, passed: false, error: error.message })
    console.error('FAIL ' + name + ': ' + error.message)
    throw error
  }
}
const account = async suffix => {
  const credentials = { username: 'http_acceptance_' + suffix + '_' + Date.now(), password: 'LocalTest2026!', nickname: 'HTTP本地验收' }
  assert.equal((await jsonRequest('/api/auth/register', { body: credentials })).status, 200)
  const login = await jsonRequest('/api/auth/login', { body: credentials })
  assert.equal(login.status, 200)
  assert.ok(login.body.token)
  return { token: login.body.token, username: credentials.username }
}
let owner
const createSession = async title => {
  const result = await jsonRequest('/api/session/create', { token: owner.token, body: { title } })
  assert.equal(result.status, 200)
  assert.ok(result.body.sessionId)
  return result.body.sessionId
}
const messages = async sessionId => {
  const result = await jsonRequest(`/api/session/${sessionId}/messages/page`, { token: owner.token })
  assert.equal(result.status, 200)
  return result.body.records
}
const stream = async (sessionId, message, token = owner.token) => {
  const started = performance.now()
  const response = await fetch(origin + '/api/chat/stream', {
    method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
    body: JSON.stringify({ sessionId, message }), signal: AbortSignal.timeout(30_000),
  })
  assert.equal(response.status, 200)
  assert.ok(response.headers.get('content-type').startsWith('text/event-stream'))
  const events = [], decoder = new TextDecoder(), reader = response.body.getReader()
  const parser = createChatStreamParser(event => events.push({ event: event.event, data: JSON.parse(event.data) }))
  let chunks = 0
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      chunks++
      parser.push(decoder.decode(value, { stream: true }))
    }
    parser.push(decoder.decode())
    parser.finish()
  } finally { reader.releaseLock() }
  return { events, chunks, elapsedMs: Math.round(performance.now() - started) }
}

try {
  const fixture = await jsonRequest('/api/user/article/1')
  assert.equal(fixture.body.title, '本地验收知识片段', '请先启动 LocalAcceptanceApplication，禁止连接业务环境')
  await check('未登录请求在真实 HTTP 安全过滤器处被拒绝', async () => {
    const result = await jsonRequest('/api/chat/stream', { body: { message: '你好' } })
    assert.equal(result.status, 401)
    return { status: result.status }
  })
  await check('注册、登录、JWT 查询当前账号通过前端代理', async () => {
    owner = await account('owner')
    const me = await jsonRequest('/api/auth/me', { token: owner.token })
    assert.equal(me.status, 200)
    assert.equal(me.body.username, owner.username)
    const direct = await fetch('http://127.0.0.1:8081/api/auth/me', { headers: { Authorization: 'Bearer ' + owner.token } })
    assert.equal(direct.status, 200)
    assert.equal((await direct.json()).username, owner.username)
    return { proxyPort: 5173, backendPort: 8081 }
  })
  await check('普通问答收到正文和 done，历史保存一问一答', async () => {
    const id = await createSession('HTTP普通问答')
    const result = await stream(id, '你好，介绍一下学习方法')
    assert.deepEqual(result.events.map(event => event.event), ['message', 'done'])
    assert.equal(result.events[1].data.sessionId, id)
    assert.match(result.events[0].data.content, /学习提示/)
    const saved = await messages(id)
    assert.deepEqual(saved.map(message => message.role), ['user', 'assistant'])
    assert.equal(saved[1].content, result.events[0].data.content)
    return { events: result.events.map(event => event.event), chunks: result.chunks, savedMessages: saved.length }
  })
  await check('金融分支的来源、已校验正文、done 按顺序发送并保存', async () => {
    const id = await createSession('HTTP来源与校验')
    const result = await stream(id, '__验收金融__ 股票与基金有什么区别？')
    assert.deepEqual(result.events.map(event => event.event), ['sources', 'message', 'done'])
    assert.equal(result.events[0].data[0].title, '本地验收知识片段')
    assert.equal(result.events[0].data[0].url, '/knowledge/1')
    assert.ok(result.events[1].data.content.includes('法规来源：[1] 本地验收知识片段'))
    const saved = await messages(id)
    assert.equal(saved.length, 2)
    assert.deepEqual(JSON.parse(saved[1].sources), result.events[0].data)
    assert.equal(saved[1].content, result.events[1].data.content)
    return { events: result.events.map(event => event.event), savedMessages: saved.length }
  })
  await check('拒绝稿被校验拦截，重试后的正文才会进入 SSE 和历史', async () => {
    const id = await createSession('HTTP校验重试')
    const result = await stream(id, '__验收重试__ 请解释股票与基金')
    assert.deepEqual(result.events.map(event => event.event), ['sources', 'message', 'done'])
    assert.doesNotMatch(JSON.stringify(result.events), /稳赚|拒绝稿/)
    const saved = await messages(id)
    assert.equal(saved.length, 2)
    assert.doesNotMatch(saved[1].content, /稳赚|拒绝稿/)
    return { savedMessages: saved.length }
  })
  await check('模型异常返回独立 error，不泄露内部细节、不保存助手成功回复', async () => {
    const id = await createSession('HTTP错误处理')
    const result = await stream(id, '__验收失败__ 请触发本地错误')
    assert.deepEqual(result.events.map(event => event.event), ['error'])
    assert.equal(result.events[0].data.message, '回复生成失败，请稍后重试')
    assert.doesNotMatch(JSON.stringify(result.events), /故障细节|IllegalStateException/)
    const saved = await messages(id)
    assert.deepEqual(saved.map(message => message.role), ['user'])
    return { events: ['error'], savedMessages: saved.length }
  })
  await check('过短或超长输入返回提示与 done，不写入消息历史', async () => {
    const id = await createSession('HTTP输入边界')
    for (const message of ['好', '问'.repeat(5001)]) {
      const result = await stream(id, message)
      assert.deepEqual(result.events.map(event => event.event), ['message', 'done'])
      assert.match(result.events[0].data.content, /请输入完整的问题|不能超过 5000/)
    }
    assert.equal((await messages(id)).length, 0)
    return { savedMessages: 0 }
  })
  await check('另一测试账号无法读取或发送到他人会话', async () => {
    const id = await createSession('HTTP归属校验')
    const other = await account('other')
    const history = await jsonRequest(`/api/session/${id}/messages/page`, { token: other.token })
    const reply = await jsonRequest('/api/chat/stream', { token: other.token, body: { sessionId: id, message: '越权测试消息' } })
    assert.equal(history.status, 404)
    assert.equal(reply.status, 404)
    assert.equal((await messages(id)).length, 0)
    return { historyStatus: history.status, streamStatus: reply.status, savedMessages: 0 }
  })
  await check('聊天模式明确为本地测试，用量和额度统计仅管理员可见', async () => {
    assert.equal((await jsonRequest('/api/chat/status')).status, 401)
    const mode = await jsonRequest('/api/chat/status', { token: owner.token })
    assert.equal(mode.status, 200)
    assert.equal(mode.body.mode, 'LOCAL_TEST')
    assert.match(mode.body.description, /不消耗百炼额度/)
    assert.equal('models' in mode.body, false)
    assert.equal((await jsonRequest('/api/admin/model/status', { token: owner.token })).status, 403)
    const login = await jsonRequest('/api/auth/login', { body: { username: 'local_acceptance_admin', password: 'LocalAdminTest2026!' } })
    assert.equal(login.status, 200)
    const status = await jsonRequest('/api/admin/model/status', { token: login.body.token })
    assert.equal(status.status, 200)
    assert.equal(status.body.quota.status, 'NOT_CONNECTED')
    assert.equal(status.body.quota.remainingTokens, null)
    assert.equal(status.body.quota.balance, null)
    const chat = status.body.models.find(model => model.kind === 'CHAT')
    assert.equal(chat.state, 'LOCAL_TEST')
    assert.ok(chat.calls > 0)
    assert.ok(chat.failed > 0)
    assert.equal(chat.totalTokens, null)
    assert.equal(chat.inFlight, 0)
    assert.equal(status.body.models.find(model => model.kind === 'EMBEDDING').totalTokens, null)
    const refreshed = await jsonRequest('/api/admin/model/status', { token: login.body.token })
    assert.equal(refreshed.body.models[0].calls, chat.calls)
    return { mode: mode.body.mode, chatCalls: chat.calls, failedCalls: chat.failed, quota: 'NOT_CONNECTED' }
  })
  report.passed = true
} catch (error) {
  report.passed = false
  report.failure = error.message
  process.exitCode = 1
} finally {
  report.finishedAt = new Date().toISOString()
  await writeFile(new URL('../smart-assistant/target/chat-http-acceptance.json', import.meta.url), JSON.stringify(report, null, 2) + '\n')
  console.log(JSON.stringify({ passed: report.passed, checks: report.checks.length }))
}
