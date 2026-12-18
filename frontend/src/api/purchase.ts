import request from '@/utils/request'
import type { ApiResult, PageQuery } from '@/types/api'

export interface PreciousReceipt {
  eventId: string
  deliveryId: number
  deliveryNo: string | null
  lineNo: number | null
  date: string
  itemName: string
  originalName: string
  quantity: number | null
  unit: string | null
  unitPrice: number | null
  amount: number | null
  supplier: string | null
  actor: string | null
  confirmedAt: string | null
  mappingRequired: boolean
  mappingNote: string
  recognitionNote: string | null
}

export interface PreciousBalanceDetail {
  eventId: string
  type: 'OPENING' | 'RECEIPT' | 'USAGE' | 'LOSS'
  occurredAt: string
  department: string
  originalQuantity: number
  originalUnit: string
  quantity: number
  unit: string
  person: string
  reason: string
  source: string
  deliveryId: number | null
}

export interface PreciousBalanceRow {
  details: PreciousBalanceDetail[]
  itemName: string
  unit: string
  startDate: string
  opening: number | null
  receipts: number
  total: number | null
  usage: number
  losses: number
  remaining: number | null
  note: string
}

export interface PreciousTraceBoard {
  date: string
  fetchedAt: string
  receiptStatus: string
  usageStatus: string
  balances: PreciousBalanceRow[]
  balanceAvailable: boolean
  lossDetailsVisible: boolean
  draftCount: number
  confirmedLineCount: number
  unclassifiedLineCount: number
  receipts: PreciousReceipt[]
  losses: PreciousRegistrationEvent[]
  missingReasons: string[]
  manualEvents: TraceManualEvent[]
  openingCount: number
  usageRecords: PreciousRegistrationEvent[]
}

export interface PreciousRegistrationEvent {
  eventId: string
  itemName: string
  department: string
  person: string
  quantity: number
  unit: string
  reason: string
  occurredAt: string
  demo: boolean
}

export interface TraceManualEvent {
  eventId: string
  type: 'OPENING' | 'USAGE'
  occurredAt: string
  itemName: string
  department: string
  quantity: number
  unit: string
  actor: string
  sourceNo: string
  sourceLine: string
  remark: string
  batchId: string
  importedBy: string
  importedAt: string
}

export interface TraceImportPreview {
  fileHash: string
  validCount: number
  errorCount: number
  rows: {
    rowNo: number; type: string; occurredAt: string; itemName: string; department: string
    quantity: number | null; unit: string; actor: string; sourceNo: string; sourceLine: string; remark: string; errors: string[]
  }[]
}

export interface TraceImportBatch {
  id: string; fileName: string; rowCount: number; status: 'ACTIVE' | 'VOID'
  importedBy: string; importedAt: string; voidedBy: string | null; voidedAt: string | null; voidReason: string | null
}

export function downloadTraceImportTemplate() {
  return request.get<Blob>('/purchase/precious-trace/import/template', { responseType: 'blob' }).then(res => res.data)
}
export function previewTraceImport(file: File) {
  const form = new FormData(); form.append('file', file)
  return request.post<ApiResult<TraceImportPreview>>('/purchase/precious-trace/import/preview', form).then(take)
}
export function confirmTraceImport(file: File, fileHash: string, usageExcludesLosses: boolean) {
  const form = new FormData(); form.append('file', file); form.append('fileHash', fileHash)
  form.append('usageExcludesLosses', String(usageExcludesLosses))
  return request.post<ApiResult<{ batchId: string; rowCount: number }>>('/purchase/precious-trace/import/confirm', form).then(take)
}
export function fetchTraceImportBatches() {
  return request.get<ApiResult<TraceImportBatch[]>>('/purchase/precious-trace/import/batches').then(take)
}
export function voidTraceImportBatch(id: string, reason: string) {
  return request.post<ApiResult<void>>(`/purchase/precious-trace/import/batches/${id}/void`, { reason }).then(take)
}

export function fetchPreciousTrace(date: string) {
  return request.get<ApiResult<PreciousTraceBoard>>('/purchase/precious-trace', { params: { date } }).then(take)
}

function take<T>(res: { data: ApiResult<T> }) {
  return res.data.data
}

export type KitchenRole = 'admin' | 'buyer' | 'employee' | 'warehouse'
export type KitchenStatus = 'pending' | 'approved' | 'returned' | 'emergency_pending'

export interface KitchenAccount {
  id: string
  username: string
  name: string
  role: KitchenRole
  department: string | null
}

export interface KitchenHistory {
  action: string
  actor: string
  at: string
  reason?: string
}

export interface KitchenRequisition {
  id: string
  date: string
  department: string
  itemNumber: number | null
  sourceRow?: number | null
  category: string
  itemName: string
  quantity: number
  unit: string
  note: string
  person: string
  accountId: string
  status: KitchenStatus
  submittedAt: string
  history: KitchenHistory[]
  source?: string
  recvUnit?: string | null
  recvQty?: number | null
  unitPrice?: number | null
  amount?: number | null
  receivedAt?: string | null
  emergency?: boolean
  emergencyFlowId?: string | null
  emergencyFlowStatus?: 'pending' | 'approved' | 'rejected' | null
  emergencyCurrentStep?: number | null
  emergencyTotalSteps?: number | null
  emergencyCurrentStepName?: string | null
}

export interface KitchenLoss {
  recordType: 'USAGE' | 'LOSS'
  demo: boolean
  id: string
  itemName: string
  department: string
  person: string
  accountId: string
  quantity: number
  unit: string
  reason: string
  createdAt: string
}

export interface KitchenBoard {
  role: KitchenRole
  department: string | null
  currentAccount: KitchenAccount
  departments: string[]
  categories: string[]
  requisitions: KitchenRequisition[]
  losses: KitchenLoss[]
  urgentPendingByDate: Record<string, number>
  preciousItems: string[]
  collection?: KitchenCollectionWindow
  updatedAt: string
}

export interface KitchenCollectionWindow {
  cutoffTime: string
  serverNow: string
  timezone: string
  updatedBy?: string | null
  updatedAt?: string | null
}

export type EmergencyFlowStatus = 'pending' | 'approved' | 'rejected'
export type EmergencyStepStatus = 'pending' | 'approved' | 'rejected'

export interface EmergencyStep {
  id: number
  stepNo: number
  nodeName: string
  approverRole: 'ADMIN' | 'BUYER' | string
  approverRoleName: string
  status: EmergencyStepStatus
  approverName?: string | null
  comment?: string | null
  actedAt?: string | null
  actionable?: boolean
}

export interface EmergencyCc {
  id: number
  flowId: string
  recipientId: number
  recipientName: string
  recipientRole: string
  createdAt: string
  readAt?: string | null
}

export interface EmergencyItem {
  id: string
  category: string
  itemName: string
  quantity: number
  unit: string
  note: string
}

export interface EmergencyFlow {
  id: string
  date: string
  department: string
  applicantName: string
  applicantAccountId: string
  reason: string
  status: EmergencyFlowStatus
  currentStep: number
  totalSteps: number
  currentStepName: string
  createdAt: string
  finishedAt?: string | null
  actionable?: boolean
  steps: EmergencyStep[]
  ccs: EmergencyCc[]
  items: EmergencyItem[]
}

export interface EmergencyBoard {
  role: KitchenRole
  currentAccount: KitchenAccount
  flows: EmergencyFlow[]
  serverNow: string
}

export interface CatalogItem {
  itemNumber: number | null
  category: string
  itemName: string
  unit: string
  sourceRow: number
}

export interface CatalogPage {
  items: CatalogItem[]
  total: number
  categories: string[]
}

export interface KitchenLine {
  category: string
  itemName: string
  unit: string
  quantity: number
  note?: string
}

export function pingRequisition() {
  return request.get<ApiResult<string>>('/purchase/requisitions/ping')
}

export function pingDelivery() {
  return request.get<ApiResult<string>>('/purchase/deliveries/ping')
}

export interface KitchenSplit {
  id: string
  stationId: number
  station: string | null
  quantity: number
  amount: number
  remark: string | null
  operator: string | null
  updatedAt: string | null
}

export interface KitchenAllocationLine {
  id: string
  deliveryId: string
  deliveryNo: string | null
  supplier: string | null
  lineNo: number | null
  itemName: string
  unit: string
  quantity: number | null
  unitPrice: number | null
  amount: number | null
  splits: KitchenSplit[]
}

export interface KitchenAllocationBoard {
  date: string
  draftCount: number
  stations: { id: number; name: string }[]
  lines: KitchenAllocationLine[]
  total: number
  pageNum: number
  pageSize: number
  suppliers: string[]
  receiptAmount: number
  allocatedAmount: number
  missingAmounts: number
}

export interface DailyCost {
  date: string
  storeTotal: number
  assignedTotal: number
  difference: number | null
  draftCount: number
  missingAmounts: number
  kitchens: { stationId: number; kitchen: string; amount: number }[]
  lines: KitchenAllocationLine[]
}

export interface KitchenAllocationQuery extends PageQuery {
  keyword?: string
  remainingOnly?: boolean
  stationId?: number
  supplier?: string
  allocationStatus?: string
}

export function fetchKitchenAllocations(date: string, params: KitchenAllocationQuery = {}) {
  return request.get<ApiResult<KitchenAllocationBoard>>('/purchase/allocations', {
    params: { date, ...params },
  }).then(take)
}

export function saveKitchenAllocation(lineId: string, date: string, version: string,
  splits: { stationId: number | null; quantity: number | null; remark: string }[]) {
  return request.put<ApiResult<void>>(`/purchase/allocations/${lineId}`, { version, splits }, { params: { date } }).then(take)
}

export function fetchDailyCost(date: string) {
  return request.get<ApiResult<DailyCost>>('/purchase/costs', { params: { date } }).then(take)
}

export function exportDailyCost(date: string) {
  return request.get<Blob>('/purchase/costs/export', { params: { date }, responseType: 'blob' }).then(res => res.data)
}

export function fetchKitchenBoard(knownUpdatedAt?: string) {
  return request.get<ApiResult<KitchenBoard | null>>('/purchase/requisitions/board', {
    params: { knownUpdatedAt },
  }).then(take)
}

export function fetchKitchenCatalog(params: { department?: string; category?: string; q?: string; offset?: number; limit?: number }) {
  return request.get<ApiResult<CatalogPage>>('/purchase/requisitions/catalog', { params }).then(take)
}

export function submitKitchen(date: string, items: KitchenLine[], emergencyReason?: string) {
  return request.post<ApiResult<void>>('/purchase/requisitions/submit', { date, items, emergencyReason }, {
    params: { includeBoard: false },
  }).then(take)
}

export function approveKitchen(ids: string[]) {
  return request.post<ApiResult<KitchenBoard>>('/purchase/requisitions/approve', { ids }).then(take)
}

export function returnKitchen(id: string, reason: string) {
  return request.post<ApiResult<KitchenBoard>>('/purchase/requisitions/return', { id, reason }).then(take)
}

export function resubmitKitchen(body: KitchenLine & { id: string; emergencyReason?: string }) {
  return request.post<ApiResult<KitchenBoard>>('/purchase/requisitions/resubmit', body).then(take)
}

export function submitKitchenLoss(body: { recordType: 'USAGE' | 'LOSS'; itemName: string; quantity: number; unit: string; reason: string }) {
  return request.post<ApiResult<KitchenBoard>>('/purchase/requisitions/loss', body).then(take)
}

export function updateKitchenCutoff(cutoffTime: string) {
  return request.post<ApiResult<KitchenBoard>>('/purchase/requisitions/collection-config', { cutoffTime }).then(take)
}

export function fetchEmergencyBoard() {
  return request.get<ApiResult<EmergencyBoard>>('/purchase/emergency/board').then(take)
}

export function approveEmergency(flowId: string, comment?: string) {
  return request.post<ApiResult<EmergencyBoard>>('/purchase/emergency/approve', { flowId, comment }).then(take)
}

export function rejectEmergency(flowId: string, comment: string) {
  return request.post<ApiResult<EmergencyBoard>>('/purchase/emergency/reject', { flowId, comment }).then(take)
}

export function readEmergencyCc(id: number) {
  return request.post<ApiResult<EmergencyBoard>>(`/purchase/emergency/cc/${id}/read`).then(take)
}

export type DeliveryStatus = 'DRAFT' | 'CONFIRMED'
export type DeliveryMatchType = 'UNMATCHED' | 'REQ' | 'EXTRA'

export interface DeliveryMatchInfo {
  id: string
  date: string
  department: string
  category: string
  itemName: string
  quantity: number
  unit: string
  receivedQty: number
  remainingQty: number
  person: string
  note: string
}

export interface DeliveryLine {
  id: number | null
  lineNo: number | null
  productName: string
  unit: string
  qty: number | null
  unitPrice: number | null
  amount: number | null
  remark: string
  matchType: DeliveryMatchType
  matches: DeliveryLineMatch[]
}

export interface DeliveryLineMatch {
  id?: number | null
  entryId: string
  receivedQty: number
  receivedUnit: string
  amount?: number | null
  entry?: DeliveryMatchInfo | null
}

export interface DeliveryLineMatchSave {
  entryId: string
  receivedQty: number
}

export interface DeliveryView {
  id: number
  deliveryNo: string | null
  deliveryDate: string
  supplierName: string | null
  customerName: string | null
  totalAmount: number | null
  attachUrl: string | null
  rawText?: string | null
  recognitionNote?: string | null
  confidence?: number | null
  status: DeliveryStatus
  remark: string | null
  createBy?: string | null
  createTime?: string | null
  confirmedBy?: string | null
  confirmedAt?: string | null
  lines: DeliveryLine[]
}

export interface DeliveryUnitFactor {
  fromUnit: string
  toUnit: string
  factor: number
}

export interface DeliveryBoard {
  deliveries: DeliveryView[]
  unitConversions: DeliveryUnitFactor[]
  suppliers: string[]
  selectedId: number | null
  recognitionMode: string
  serverNow: string
}

export interface DeliveryLineSave {
  lineNo: number | null
  productName: string
  unit: string
  qty: number | null
  unitPrice: number | null
  amount: number | null
  remark: string
  matchType: DeliveryMatchType
  matches: DeliveryLineMatchSave[]
}

export interface DeliverySaveRequest {
  deliveryNo: string
  deliveryDate: string
  supplierName: string
  customerName: string
  remark: string
  lines: DeliveryLineSave[]
}

export function fetchDeliveryBoard() {
  return request.get<ApiResult<DeliveryBoard>>('/purchase/deliveries/board').then(take)
}

export function uploadDelivery(file: File) {
  const form = new FormData()
  form.append('file', file)
  return request.post<ApiResult<DeliveryBoard>>('/purchase/deliveries/recognize', form).then(take)
}

export function createBlankDelivery() {
  return request.post<ApiResult<DeliveryBoard>>('/purchase/deliveries/blank').then(take)
}

export function saveDelivery(id: number, body: DeliverySaveRequest) {
  return request.put<ApiResult<DeliveryBoard>>(`/purchase/deliveries/${id}`, body).then(take)
}

export function confirmDelivery(id: number) {
  return request.post<ApiResult<DeliveryBoard>>(`/purchase/deliveries/${id}/confirm`).then(take)
}

export function deleteDeliveryDraft(id: number) {
  return request.delete<ApiResult<number | DeliveryBoard>>(`/purchase/deliveries/${id}`, {
    params: { compact: true },
    timeout: 8000,
  }).then(take)
}

export function fetchDeliveryCandidates(params: { keyword?: string; date?: string }) {
  return request.get<ApiResult<DeliveryMatchInfo[]>>('/purchase/deliveries/candidates', { params }).then(take)
}
