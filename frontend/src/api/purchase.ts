import request from '@/utils/request'
import type { ApiResult } from '@/types/api'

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

export function pingAllocation() {
  return request.get<ApiResult<string>>('/purchase/allocations/ping')
}

export function pingCost() {
  return request.get<ApiResult<string>>('/purchase/costs/ping')
}

export function fetchKitchenBoard() {
  return request.get<ApiResult<KitchenBoard>>('/purchase/requisitions/board').then(take)
}

export function fetchKitchenCatalog(params: { department?: string; category?: string; q?: string; offset?: number; limit?: number }) {
  return request.get<ApiResult<CatalogPage>>('/purchase/requisitions/catalog', { params }).then(take)
}

export function submitKitchen(date: string, items: KitchenLine[], emergencyReason?: string) {
  return request.post<ApiResult<KitchenBoard>>('/purchase/requisitions/submit', { date, items, emergencyReason }).then(take)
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

export function submitKitchenLoss(body: { itemName: string; quantity: number; unit: string; reason: string }) {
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
  return request.delete<ApiResult<DeliveryBoard>>(`/purchase/deliveries/${id}`).then(take)
}

export function fetchDeliveryCandidates(params: { keyword?: string; date?: string }) {
  return request.get<ApiResult<DeliveryMatchInfo[]>>('/purchase/deliveries/candidates', { params }).then(take)
}
