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
