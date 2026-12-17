import request from '@/utils/request'
import type { ApiResult } from '@/types/api'

export function pingItems() {
  return request.get<ApiResult<string>>('/master/items/ping')
}

export function pingSuppliers() {
  return request.get<ApiResult<string>>('/master/suppliers/ping')
}

export function pingUnits() {
  return request.get<ApiResult<Record<string, number>>>('/master/units/ping')
}
