import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import type {
  AlertLog,
  AlertQuery,
  ApiResult,
  ApplyCreate,
  ApplyOrder,
  ApplyQuery,
  CheckCreate,
  CheckLine,
  CheckOrder,
  CheckQuery,
  InboundBody,
  InvItem,
  PageQuery,
  PageResult,
  StockQuery,
  StockSave,
  StockTxn,
} from '@/types/api'

function take<T>(res: { data: ApiResult<T> }) {
  return res.data.data
}

export function pageStocks(params: StockQuery) {
  return request.get<ApiResult<PageResult<InvItem>>>('/inventory/stocks', { params }).then(take)
}

export function createStock(body: StockSave) {
  return request.post<ApiResult<InvItem>>('/inventory/stocks', body).then(take)
}

export function updateStock(id: number, body: StockSave) {
  return request.put<ApiResult<InvItem>>(`/inventory/stocks/${id}`, body).then(take)
}

export function inboundStock(id: number, body: InboundBody) {
  return request.post<ApiResult<InvItem>>(`/inventory/stocks/${id}/inbound`, body).then(take)
}

export function pageStockTxns(id: number, params: PageQuery) {
  return request.get<ApiResult<PageResult<StockTxn>>>(`/inventory/stocks/${id}/txns`, { params }).then(take)
}

export function importStocks(file: Blob) {
  const form = new FormData()
  form.append('file', file)
  return request.post<ApiResult<number>>('/inventory/stocks/import', form).then(take)
}

export async function downloadStockTemplate() {
  const res = await request.get<Blob>('/inventory/stocks/template', { responseType: 'blob' })
  const header = res.headers['content-type']
  const type = typeof header === 'string' ? header : ''
  const blob = res.data
  if (type.includes('json')) {
    const text = await blob.text()
    let msg = '模板下载失败'
    try {
      const body = JSON.parse(text) as ApiResult<unknown>
      if (body.msg) msg = body.msg
    } catch {
      msg = '模板下载失败'
    }
    ElMessage.error(msg)
    return
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = '用品台账导入模板.xlsx'
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function pageApplies(params: ApplyQuery) {
  return request.get<ApiResult<PageResult<ApplyOrder>>>('/inventory/applies', { params }).then(take)
}

export function getApply(id: number) {
  return request.get<ApiResult<ApplyOrder>>(`/inventory/applies/${id}`).then(take)
}

export function createApply(body: ApplyCreate) {
  return request.post<ApiResult<ApplyOrder>>('/inventory/applies', body).then(take)
}

export function reviewApply(id: number, decision: 'APPROVED' | 'REJECTED', remark?: string) {
  return request.patch<ApiResult<ApplyOrder>>(`/inventory/applies/${id}/approval`, { decision, remark }).then(take)
}

export function pageAlerts(params: AlertQuery) {
  return request.get<ApiResult<PageResult<AlertLog>>>('/inventory/alerts', { params }).then(take)
}

export function pageChecks(params: CheckQuery) {
  return request.get<ApiResult<PageResult<CheckOrder>>>('/inventory/checks', { params }).then(take)
}

export function listCheckDiffs(checkId?: number) {
  return request
    .get<ApiResult<CheckLine[]>>('/inventory/checks/diffs', { params: { checkId } })
    .then(take)
}

export function createCheck(body: CheckCreate) {
  return request.post<ApiResult<CheckOrder>>('/inventory/checks', body).then(take)
}
