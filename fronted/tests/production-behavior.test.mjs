import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { transformSync } from 'esbuild'
import axios from 'axios'

const client = () => {
  const entries = new Map([['token', 'active-token'], ['role', 'USER']])
  const notices = []
  const browser = { location: { href: '/chat' } }
  const storage = { getItem: key => entries.get(key), removeItem: key => entries.delete(key) }
  const module = { exports: {} }
  const compiled = transformSync(readFileSync(new URL('../src/utils/request.js', import.meta.url), 'utf8'), { format: 'cjs' }).code
  new Function('require', 'module', 'exports', 'sessionStorage', 'window', compiled)(name => {
    if (name === 'axios') return axios
    if (name === 'element-plus') return { ElMessage: { error: value => notices.push(value) } }
    throw new Error('未知依赖：' + name)
  }, module, module.exports, storage, browser)
  const request = module.exports.default
  const fail = status => {
    request.defaults.adapter = async config => {
      const error = new Error('HTTP ' + status)
      error.config = config
      error.response = { status, data: { message: status === 403 ? '没有权限执行此操作' : '登录已过期' } }
      throw error
    }
  }
  return { request, fail, entries, notices, browser }
}

test('权限不足保留当前登录身份及所在页面', async () => {
  const state = client()
  state.fail(403)
  await assert.rejects(state.request.get('/admin/model/status'))
  assert.equal(state.entries.get('token'), 'active-token')
  assert.equal(state.browser.location.href, '/chat')
  assert.deepEqual(state.notices, ['没有权限执行此操作'])
})

test('认证失效清除会话并引导重新登录', async () => {
  const state = client()
  state.fail(401)
  await assert.rejects(state.request.get('/user/profile'))
  assert.equal(state.entries.has('token'), false)
  assert.equal(state.browser.location.href, '/auth/login')
})
