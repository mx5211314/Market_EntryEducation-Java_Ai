import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { compileScript, parse } from '@vue/compiler-sfc'
import { transformSync } from 'esbuild'
import * as vue from 'vue'

const deferred = () => {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}
const cache = new Map()
const component = (name, api = {}, http = {}) => {
  if (!cache.has(name)) {
    const descriptor = parse(readFileSync(new URL('../src/views/' + name + '.vue', import.meta.url), 'utf8')).descriptor
    cache.set(name, transformSync(compileScript(descriptor, { id: name }).content, { format: 'cjs', target: 'es2022' }).code)
  }
  const cleanup = [], notices = [], events = []
  const entries = new Map([['userInfo', JSON.stringify({ username: 'fixture', nickname: '旧昵称' })]])
  const browserStorage = { getItem: key => entries.get(key) ?? null, setItem: (key, value) => entries.set(key, value) }
  const dependencies = {
    vue: { ...vue, onMounted() {}, onBeforeUnmount: fn => cleanup.push(fn) },
    axios: { get: async () => ({ data: { username: 'fixture', nickname: '原昵称', avatar: '/old.png' } }), put: async () => ({}), ...http },
    'vue-router': { useRouter: () => ({ push() {} }) },
    'element-plus': { ElMessage: Object.fromEntries(['success', 'error', 'warning'].map(type => [type, message => notices.push({ type, message })])), ElMessageBox: {} },
    '@element-plus/icons-vue': {},
    '@/utils/useNarrowScreen': { useNarrowScreen: () => vue.ref(false) },
    '@/api/frontend': { getStudyStats: async () => ({ percent: 0, readCount: 0, total: 3, recent: [] }), ...api },
    '@/api/admin': api,
  }
  const module = { exports: {} }
  new Function('require', 'module', 'exports', 'sessionStorage', 'window', cache.get(name))(key => {
    assert.ok(key in dependencies, '未知依赖：' + key)
    return dependencies[key]
  }, module, module.exports, browserStorage, { dispatchEvent: event => events.push(event.type) })
  const scope = vue.effectScope()
  const state = scope.run(() => module.exports.default.setup({}, { expose() {} }))
  return { state, notices, entries, events, close: () => { cleanup.forEach(fn => fn()); scope.stop() } }
}

test('资料首次加载失败禁止保存空资料，重试后恢复', async () => {
  let fail = true, writes = 0
  const f = component('ProfileView', {}, { get: async () => {
    if (fail) throw new Error('断网')
    return { data: { username: 'fixture' } }
  }, put: async () => { writes++ } })
  await f.state.loadProfile()
  assert.equal(f.state.profileLoaded.value, false)
  assert.match(f.state.profileError.value, /加载失败/)
  assert.equal(f.state.profileLoading.value, false)
  assert.equal(await f.state.saveProfile(), false)
  assert.equal(writes, 0)
  fail = false
  await f.state.loadProfile()
  assert.equal(f.state.profileLoaded.value, true)
  assert.equal(f.state.profileError.value, '')
  f.close()
})

test('资料保存等待中不能重复提交，保存失败保留输入并恢复按钮', async () => {
  const request = deferred()
  let writes = 0
  const f = component('ProfileView', {}, { put: () => { writes++; return request.promise } })
  await f.state.loadProfile()
  f.state.profile.value.nickname = '保留的昵称'
  const first = f.state.saveProfile()
  assert.equal(f.state.savingProfile.value, true)
  assert.equal(await f.state.saveProfile(), false)
  assert.equal(writes, 1)
  request.reject(new Error('保存失败'))
  assert.equal(await first, false)
  assert.equal(f.state.profile.value.nickname, '保留的昵称')
  assert.equal(f.state.savingProfile.value, false)
  assert.equal(f.notices.filter(n => n.type === 'success').length, 0)
  f.close()
})

test('资料正确手机号可以保存，成功同步昵称并通知导航更新', async () => {
  let writes = 0
  const f = component('ProfileView', {}, { put: async () => { writes++ } })
  await f.state.loadProfile()
  f.state.profile.value.phone = '123'
  assert.equal(await f.state.saveProfile(), false)
  assert.equal(writes, 0)
  f.state.profile.value.phone = '13800138000'
  f.state.profile.value.nickname = '新昵称'
  assert.equal(await f.state.saveProfile(), true)
  assert.equal(writes, 1)
  assert.equal(JSON.parse(f.entries.get('userInfo')).nickname, '新昵称')
  assert.deepEqual(f.events, ['profile-updated'])
  f.close()
})

test('头像在上传前拦截格式与超过5MB的图片，上传失败恢复可用', async () => {
  const f = component('ProfileView')
  await f.state.loadProfile()
  assert.equal(f.state.beforeAvatarUpload({ type: 'image/gif', size: 100 }), false)
  assert.equal(f.state.beforeAvatarUpload({ type: 'image/png', size: 5 * 1024 * 1024 + 1 }), false)
  assert.equal(f.state.avatarUploading.value, false)
  assert.equal(f.state.beforeAvatarUpload({ type: 'image/jpeg', size: 5 * 1024 * 1024 }), true)
  assert.equal(f.state.avatarUploading.value, true)
  assert.equal(f.state.beforeAvatarUpload({ type: 'image/png', size: 100 }), false)
  f.state.handleAvatarError()
  assert.equal(f.state.avatarUploading.value, false)
  assert.match(f.notices.at(-1).message, /上传失败/)
  f.close()
})

test('头像上传成功但保存被拒绝时恢复原头像，不显示成功', async () => {
  const f = component('ProfileView', {}, { put: async () => { throw new Error('写入失败') } })
  await f.state.loadProfile()
  assert.equal(f.state.beforeAvatarUpload({ type: 'image/png', size: 100 }), true)
  await f.state.handleAvatarSuccess({ errno: 0, data: { url: '/new.png' } })
  assert.equal(f.state.profile.value.avatar, '/old.png')
  assert.equal(f.state.avatarUploading.value, false)
  assert.equal(f.state.savingProfile.value, false)
  assert.equal(f.notices.filter(n => n.type === 'success').length, 0)
  f.close()
})

test('修改密码等待时阻止重复提交，失败保留密码输入', async () => {
  const request = deferred()
  let writes = 0
  const f = component('ProfileView', {}, { put: () => { writes++; return request.promise } })
  f.state.passwordForm.value = { oldPassword: 'old-password', newPassword: 'new-password' }
  const first = f.state.changePassword()
  await f.state.changePassword()
  assert.equal(writes, 1)
  assert.equal(f.state.savingPassword.value, true)
  request.reject(new Error('旧密码不正确'))
  await first
  assert.equal(f.state.savingPassword.value, false)
  assert.equal(f.state.passwordForm.value.newPassword, 'new-password')
  f.close()
})

test('学习进度首次失败不伪装成零，成功后的有效0值和刷新失败均保留', async () => {
  let fail = true
  const f = component('ProfileView', { getStudyStats: async () => {
    if (fail) throw new Error('断网')
    return { percent: 0, readCount: 0, total: 3, recent: [{ articleId: 1 }] }
  } })
  await f.state.loadStudy()
  assert.equal(f.state.studyLoaded.value, false)
  assert.match(f.state.studyError.value, /加载失败/)
  fail = false
  await f.state.loadStudy()
  assert.equal(f.state.studyLoaded.value, true)
  assert.equal(f.state.study.value.percent, 0)
  assert.equal(f.state.studyError.value, '')
  fail = true
  await f.state.loadStudy()
  assert.equal(f.state.study.value.total, 3)
  assert.equal(f.state.study.value.recent[0].articleId, 1)
  assert.equal(f.state.studyLoading.value, false)
  f.close()
})

for (const [name, apiName, listName, loadName] of [
  ['AdminUserView', 'getAdminUserList', 'users', 'loadUsers'],
  ['AdminArticleView', 'getAdminArticleList', 'articles', 'loadArticles'],
]) {
  test(name + ' 首次失败与空列表区分，翻页失败保留旧结果，重试后提交页码', async () => {
    let fail = true
    const f = component(name, { [apiName]: async params => {
      if (fail) throw new Error('断网')
      return { records: [{ id: params.pageNum }], total: 23 }
    } })
    await f.state[loadName]()
    assert.match(f.state.loadError.value, /加载失败/)
    assert.equal(f.state.loading.value, false)
    fail = false
    await f.state[loadName]()
    fail = true
    await f.state.changePage(2)
    assert.equal(f.state[listName].value[0].id, 1)
    assert.equal(f.state.total.value, 23)
    assert.equal(f.state.pageNum.value, 1)
    assert.equal(f.state.requestedPage.value, 2)
    fail = false
    await f.state[loadName](f.state.requestedPage.value)
    assert.equal(f.state.pageNum.value, 2)
    assert.equal(f.state[listName].value[0].id, 2)
    assert.equal(f.state.loadError.value, '')
    f.close()
  })

  test(name + ' 快速翻页迟到响应不覆盖新结果，末页清空回到有效页', async () => {
    const late = deferred()
    const f = component(name, { [apiName]: params => params.pageNum === 1 ? late.promise : Promise.resolve({
      records: params.pageNum === 2 ? [{ id: 2 }] : [], total: 11,
    }) })
    const old = f.state[loadName](1)
    await f.state[loadName](3)
    assert.equal(f.state.pageNum.value, 2)
    late.reject(new Error('旧请求失败'))
    await old
    assert.equal(f.state[listName].value[0].id, 2)
    assert.equal(f.state.loadError.value, '')
    assert.equal(f.state.loading.value, false)
    f.close()
  })
}
