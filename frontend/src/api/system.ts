import request from '@/utils/request'
import type {
  ApiResult,
  LoginBody,
  LoginResult,
  PageResult,
  RoleInfo,
  StationInfo,
  UserInfo,
  UserQuery,
  UserSave,
} from '@/types/api'

function take<T>(res: { data: ApiResult<T> }) {
  return res.data.data
}

export function login(body: LoginBody) {
  return request.post<ApiResult<LoginResult>>('/system/auth/login', body).then(take)
}

export function fetchMe() {
  return request.get<ApiResult<UserInfo>>('/system/auth/me').then(take)
}

export function pageUsers(params: UserQuery) {
  return request.get<ApiResult<PageResult<UserInfo>>>('/system/users', { params }).then(take)
}

export function createUser(body: UserSave) {
  return request.post<ApiResult<UserInfo>>('/system/users', body).then(take)
}

export function updateUser(body: UserSave) {
  return request.put<ApiResult<UserInfo>>('/system/users', body).then(take)
}

export function changeUserStatus(id: number, status: number) {
  return request.put<ApiResult<null>>(`/system/users/${id}/status`, { status }).then(() => undefined)
}

export function listRoles() {
  return request.get<ApiResult<RoleInfo[]>>('/system/roles').then(take)
}

export function listStations() {
  return request.get<ApiResult<StationInfo[]>>('/system/stations').then(take)
}
