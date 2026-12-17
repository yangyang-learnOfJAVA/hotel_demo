export interface ApiResult<T> {
  code: number
  msg: string
  data: T
}

export interface PageQuery {
  pageNum?: number
  pageSize?: number
}

export interface PageResult<T> {
  total: number
  rows: T[]
}

export interface UserInfo {
  id: number
  username: string
  realName: string
  mobile?: string
  stationId?: number | null
  stationName?: string
  /** 1 启用，0 停用 */
  status: number
  remark?: string
  roleIds?: number[]
  /** 角色编码，如 ADMIN */
  roles?: string[]
  createTime?: string
}

export interface LoginResult {
  token: string
  userInfo: UserInfo
}

export interface LoginBody {
  username: string
  password: string
}

export interface UserQuery extends PageQuery {
  status?: number
  username?: string
  realName?: string
}

export interface UserSave {
  id?: number
  username: string
  password?: string
  realName: string
  mobile?: string
  stationId?: number | null
  status?: number
  remark?: string
  roleIds?: number[]
}

export interface RoleInfo {
  id: number
  roleCode: string
  roleName: string
  sortNo?: number
  status?: number
  remark?: string
}

export interface StationInfo {
  id: number
  stationCode: string
  stationName: string
  sortNo?: number
  status?: number
  remark?: string
}

/** KITCHEN / OFFICE built-ins; CUSTOM stores the user supplied name in kindName. */
export type ItemKind = 'KITCHEN' | 'OFFICE' | 'CUSTOM' | string

export interface InvItem {
  id: number
  mdItemId?: number | null
  itemName: string
  kind: ItemKind
  kindName?: string
  spec?: string
  unit?: string
  quantity: number
  safetyQty: number
  /** 1 贵重品 */
  preciousFlag: number
  alertMobile?: string
  lastAlertTime?: string
  status?: number
  remark?: string
  createTime?: string
  updateTime?: string
  /** 当前有待审批的用品资料修改（仅接口返回，非表字段） */
  pendingApproval?: boolean
  pendingFlowId?: string
  pendingChangeNo?: string
}

export interface StockQuery extends PageQuery {
  itemName?: string
  kind?: string
  kindName?: string
  preciousFlag?: number
  lowStock?: boolean
}

export interface StockSave {
  mdItemId?: number | null
  itemName: string
  kind: string
  kindName?: string
  spec?: string
  unit?: string
  quantity?: number
  safetyQty?: number
  preciousFlag?: number
  alertMobile?: string
  remark?: string
  status?: number
  changeReason?: string
}

export interface InboundBody {
  qty: number
  remark?: string
}

export interface StockTxn {
  id: number
  itemId: number
  /** IN 入库，OUT_APPLY 申领，ADJUST 调整 */
  txnType: string
  qty: number
  qtyBefore: number
  qtyAfter: number
  bizId?: number
  bizNo?: string
  remark?: string
  createTime?: string
}

export interface StockFieldChange {
  field: string
  label: string
  before: string
  after: string
}

export interface ApprovalStep {
  id: number
  stepNo: number
  nodeName: string
  approverRole: string
  approverRoleName?: string
  status: 'pending' | 'approved' | 'rejected' | string
  approverId?: number | null
  approverName?: string
  comment?: string
  actedAt?: string
  actionable: boolean
}

export interface ApprovalCc {
  id: number
  flowId: string
  recipientId: number
  recipientName: string
  createdAt?: string
  readAt?: string | null
}

export interface ApprovalFlow {
  id: string
  businessType: 'APPLY' | 'STOCK_EDIT' | string
  businessTypeName?: string
  businessId: number
  bizNo: string
  title: string
  applicantId?: number
  applicantName: string
  reason?: string
  status: 'pending' | 'approved' | 'rejected' | string
  currentStep: number
  totalSteps: number
  currentStepName?: string
  createdAt?: string
  finishedAt?: string
  actionable: boolean
  details: string[]
  steps: ApprovalStep[]
  ccs: ApprovalCc[]
}

export interface ApprovalBoard {
  role: string
  accountId: number
  accountName: string
  accountRoleName?: string
  serverNow?: string
  flows: ApprovalFlow[]
}

export interface StockChangeLog {
  id: number
  changeNo: string
  itemId: number
  itemName: string
  status: 'APPLIED' | 'PENDING' | 'APPROVED' | 'REJECTED' | string
  applicantId?: number
  applicantName?: string
  reason?: string
  flowId?: string
  appliedAt?: string
  createTime?: string
  updateTime?: string
  changes?: StockFieldChange[]
  flow?: ApprovalFlow
}

export interface StockChangeQuery extends PageQuery {
  itemId?: number
  status?: string
}

export interface StockLedger {
  id: number
  itemId: number
  period: string
  sourceKey: string
  sourceSheet: string
  sourceRow: number
  serialNo?: string
  itemName: string
  categoryName?: string
  inboundDate?: string
  location?: string
  supplier?: string
  unit?: string
  openingQty: number
  openingPrice: number
  openingAmount: number
  purchaseQty: number
  purchasePrice: number
  purchaseAmount: number
  issueQty: number
  issuePrice: number
  issueAmount: number
  transferQty: number
  transferPrice: number
  transferAmount: number
  profitLossQty: number
  profitLossPrice: number
  profitLossAmount: number
  closingQty: number
  closingPrice: number
  closingAmount: number
  createTime?: string
}

export interface StockLedgerQuery extends PageQuery {
  period?: string
  itemName?: string
}

export interface StockInbound {
  id: number
  categoryName?: string
  estimateLabel?: string
  supplierName: string
  inboundDate: string
  departmentName?: string
  materialName: string
  spec?: string
  unit: string
  quantity: number
  /** 送货单价/抵扣税单价（保存后由系统重算） */
  taxExcludedUnitPrice: number
  /** 抵扣税金额（不含税金额，保存后由系统重算） */
  taxExcludedAmount: number
  checker?: string
  receiver?: string
  taxRate: string
  /** 送货单单价 */
  receiptUnitPrice: number
  /** 税额（保存后由系统重算） */
  taxAmount: number
  /** 送货单金额（含税金额，保存后由系统重算） */
  receiptAmount: number
  inboundNo?: string
  /** 发票联 */
  invoiceType?: string
  planNo?: string
  remark?: string
  period?: string
  sourceKey?: string
  sourceSheet?: string
  sourceRow?: number
  createTime?: string
  updateTime?: string
  updateBy?: string
}

export interface StockInboundQuery extends PageQuery {
  beginDate?: string
  endDate?: string
  supplierName?: string
  categoryName?: string
  keyword?: string
}

/** 仅输入/业务字段可编辑；金额与抵扣税单价由后端重算。 */
export interface StockInboundUpdate {
  categoryName?: string
  estimateLabel?: string
  supplierName: string
  inboundDate: string
  departmentName?: string
  materialName: string
  spec?: string
  unit: string
  quantity: number
  checker?: string
  receiver?: string
  taxRate: string
  receiptUnitPrice: number
  inboundNo?: string
  invoiceType?: string
  planNo?: string
  remark?: string
}

export interface StockInboundSummaryRow {
  period: string
  lineCount: number
  supplierCount: number
  receiptAmount: number
  taxExcludedAmount: number
  taxAmount: number
}

export interface StockInboundSummary {
  groupBy: 'day' | 'month' | string
  rows: StockInboundSummaryRow[]
  total: {
    lineCount: number
    supplierCount: number
    receiptAmount: number
    taxExcludedAmount: number
    taxAmount: number
  }
}

export interface StockInboundOptions {
  suppliers: string[]
  categories: string[]
  taxRates: string[]
}

export interface StockInboundChangeLog {
  id: number
  inboundId: number
  materialName: string
  operator: string
  createTime?: string
  changes?: StockFieldChange[]
}

export interface ApplyLine {
  id?: number
  applyId?: number
  itemId: number
  itemName?: string
  unit?: string
  applyQty: number
}

export interface ApplyOrder {
  id: number
  applyNo: string
  applicantId?: number
  applicantName?: string
  purpose?: string
  /** DONE 已扣库存 */
  status?: string
  approvalStatus?: 'PENDING' | 'APPROVED' | 'REJECTED'
  approvedBy?: string
  approvedAt?: string
  reviewRemark?: string
  remark?: string
  createTime?: string
  lines?: ApplyLine[]
  flow?: ApprovalFlow
}

export interface ApplyQuery extends PageQuery {
  applicantName?: string
  itemName?: string
  beginTime?: string
  endTime?: string
}

export interface ApplyCreate {
  purpose?: string
  lines: { itemId: number; applyQty: number }[]
}

export interface AlertLog {
  id: number
  itemId?: number
  itemName?: string
  quantity?: number
  safetyQty?: number
  mobile?: string
  content?: string
  /** SUCCESS / FAIL */
  sendStatus?: string
  errorMsg?: string
  createTime?: string
}

export interface AlertQuery extends PageQuery {
  itemName?: string
  mobile?: string
  sendStatus?: string
}

export interface CheckLine {
  id?: number
  checkId?: number
  itemId: number
  itemName?: string
  unit?: string
  bookQty?: number
  actualQty?: number
  diffQty?: number
  remark?: string
}

export interface CheckOrder {
  id: number
  checkNo: string
  checkDate?: string
  /** DONE 已录入 */
  status?: string
  remark?: string
  createTime?: string
  lines?: CheckLine[]
}

export interface CheckQuery extends PageQuery {
  beginDate?: string
  endDate?: string
}

export interface CheckCreate {
  checkDate?: string
  remark?: string
  lines: { itemId: number; actualQty: number; remark?: string }[]
}
