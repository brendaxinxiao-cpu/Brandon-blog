// Per-tab state keeps concurrent logins in different tabs independent.
const issuer = (process.env.VUE_APP_SSO_ISSUER || '').replace(/\/$/, '')
export const ssoEnabled = Boolean(issuer)

function encode(bytes) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function redirectUri(client) {
  return location.origin + process.env.BASE_URL + (client === 'admin' ? 'login' : '')
}

export async function startSso(client) {
  const verifier = encode(crypto.getRandomValues(new Uint8Array(32)))
  const state = encode(crypto.getRandomValues(new Uint8Array(32)))
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))
  const url = new URL(issuer + '/oauth2/authorize')
  url.search = new URLSearchParams({
    client_id: client, redirect_uri: redirectUri(client), response_type: 'code',
    scope: 'openid', state, code_challenge_method: 'S256', code_challenge: encode(new Uint8Array(digest))
  }).toString()
  sessionStorage.setItem('sso:' + client, JSON.stringify({ verifier, state, time: Date.now() }))
  location.assign(url.href)
}

export async function finishSso(client) {
  const key = 'sso:' + client
  const query = new URLSearchParams(location.search)
  if (!ssoEnabled || location.origin + location.pathname !== redirectUri(client) ||
      !query.has('state') || (!query.has('code') && !query.has('error'))) return
  const pending = JSON.parse(sessionStorage.getItem(key) || 'null')
  history.replaceState(history.state, '', location.pathname)
  if (!pending || pending.state !== query.get('state')) throw new Error('登录状态不匹配')
  sessionStorage.removeItem(key)
  if (query.has('error') || Date.now() - pending.time > 600000) throw new Error('授权取消或过期')
  const response = await fetch('/api/users/sso', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ client, code: query.get('code'), verifier: pending.verifier })
  })
  const result = await response.json()
  if (!result.flag || !result.data || !result.data.token) throw new Error('登录失败，请检查账号权限')
  sessionStorage.setItem('sso:active', client)
  return result.data
}

// The existing API invalidates the business session. Confirm center logout separately.
export function exitSso(client) {
  if (!ssoEnabled || sessionStorage.getItem('sso:active') !== client) return false
  sessionStorage.removeItem('sso:active')
  location.assign(issuer + '/signout')
  return true
}
