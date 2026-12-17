const TOKEN_KEY = 'token'
const USER_KEY = 'userInfo'

export function readToken() {
  return sessionStorage.getItem(TOKEN_KEY) || ''
}

export function readUserInfo<T>(): T | null {
  const raw = sessionStorage.getItem(USER_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as T
  } catch {
    return null
  }
}

export function writeSession(token: string, userInfo: unknown) {
  sessionStorage.setItem(TOKEN_KEY, token)
  sessionStorage.setItem(USER_KEY, JSON.stringify(userInfo))
}

export function clearSession() {
  sessionStorage.removeItem(TOKEN_KEY)
  sessionStorage.removeItem(USER_KEY)
}
