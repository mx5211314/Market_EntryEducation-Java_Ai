const STATE_KEY = 'oauthPendingState'
const MAX_AGE = 10 * 60 * 1000

export const rememberOAuthState = (url, storage = sessionStorage, now = Date.now()) => {
  const state = new URL(url).searchParams.get('state')
  if (!state) throw new Error('授权地址缺少校验参数，请重新发起登录')
  storage.setItem(STATE_KEY, JSON.stringify({ state, expiresAt: now + MAX_AGE }))
}

export const consumeOAuthState = (state, storage = sessionStorage, now = Date.now()) => {
  const raw = storage.getItem(STATE_KEY)
  storage.removeItem(STATE_KEY)
  try {
    const pending = JSON.parse(raw)
    return typeof state === 'string' && !!state && pending?.state === state && pending.expiresAt > now
  } catch {
    return false
  }
}
