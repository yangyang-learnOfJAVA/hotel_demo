import axios, { type AxiosError } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult } from '@/types/api'
import { clearSession, readToken } from '@/utils/session'

const request = axios.create({
  baseURL: '/api',
  timeout: 30000,
})

let leaving = false

function kickToLogin(message?: string) {
  clearSession()
  if (window.location.pathname === '/login') {
    ElMessage.error(message || '登录已失效，请重新登录')
    return
  }
  if (leaving) return
  leaving = true
  ElMessage.error(message || '登录已失效，请重新登录')
  const redirect = encodeURIComponent(window.location.pathname + window.location.search)
  window.location.assign(`/login?redirect=${redirect}`)
}

function isLoginRequest(url?: string) {
  return !!url && url.includes('/auth/login')
}

function responseMsg(error: AxiosError<ApiResult<unknown>>) {
  const data = error.response?.data
  if (data && typeof data === 'object' && 'msg' in data && data.msg) return String(data.msg)
  return ''
}

function errorText(error: AxiosError<ApiResult<unknown>>) {
  if (error.code === 'ECONNABORTED') return '请求超时'
  if (!error.response) return '网络异常，请确认后端已启动'
  const msg = responseMsg(error)
  if (msg) return msg
  if (error.response.status === 403) return '没有权限执行此操作'
  if (error.response.status >= 500) return '服务异常'
  return '请求失败'
}

request.interceptors.request.use((config) => {
  const token = readToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

request.interceptors.response.use(
  (response) => {
    if (response.config.responseType === 'blob' || response.data instanceof Blob) {
      return response
    }
    const body = response.data as ApiResult<unknown>
    if (body && typeof body.code === 'number' && body.code !== 200) {
      if (body.code === 401 && !isLoginRequest(response.config.url)) {
        kickToLogin(body.msg)
        return Promise.reject(body)
      }
      ElMessage.error(body.msg || '请求失败')
      return Promise.reject(body)
    }
    return response
  },
  (error: AxiosError<ApiResult<unknown>>) => {
    const status = error.response?.status
    if (status === 401) {
      kickToLogin()
      return Promise.reject(error)
    }
    ElMessage.error(errorText(error))
    return Promise.reject(error)
  },
)

export default request
