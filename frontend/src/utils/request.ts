import axios, { type AxiosError } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult } from '@/types/api'
import { clearSession, readToken } from '@/utils/session'

const request = axios.create({
  baseURL: '/api',
  timeout: 30000,
})

let leaving = false

export class RequestFailure extends Error {}

function fail(message: string, expired = false): never {
  if (expired) kickToLogin()
  else ElMessage.error(message)
  throw new RequestFailure(message)
}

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

async function responseBody(data: unknown): Promise<Partial<ApiResult<unknown>> | undefined> {
  if (data instanceof Blob && data.type.includes('json')) {
    try {
      data = JSON.parse(await data.text())
    } catch {
      return
    }
  }
  if (data && typeof data === 'object' && !(data instanceof Blob)) {
    return data as Partial<ApiResult<unknown>>
  }
}

function errorText(status?: number, message?: string) {
  if (status && status >= 500) return '服务暂时无法处理请求，请稍后重试'
  if (message) return message
  if (status === 401) return '账号或密码不正确，请核对后重试'
  if (status === 403) return '当前账号没有权限执行此操作'
  if (status === 404) return '请求的内容不存在，请刷新页面后重试'
  if (status === 413) return '上传文件过大，请缩小文件后重试'
  return '请求未完成，请检查输入后重试'
}

request.interceptors.request.use((config) => {
  const token = readToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

request.interceptors.response.use(
  async (response) => {
    const body = await responseBody(response.data)
    const download = response.config.responseType === 'blob'
    if (download && response.data instanceof Blob && response.data.size > 0
        && !/json|text\/html/i.test(response.data.type)) return response
    if (!download && body?.code === 200) return response
    if (typeof body?.code === 'number' && body.code !== 200) {
      fail(body.msg === '系统异常' ? errorText(500) : body.msg || errorText(body.code), body.code === 401 && !isLoginRequest(response.config.url))
    }
    fail(download ? '下载失败，请刷新页面后重试' : '服务返回的数据有误，请稍后重试')
  },
  async (error: AxiosError<ApiResult<unknown>>) => {
    if (error.code === 'ERR_CANCELED') throw new RequestFailure('请求已取消')
    if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
      fail('请求超时，请稍后重试')
    }
    if (!error.response) fail('暂时无法连接服务，请检查网络后重试')
    const status = error.response.status
    const body = await responseBody(error.response.data)
    fail(errorText(status, body?.msg), status === 401 && !isLoginRequest(error.config?.url))
  },
)

export default request
