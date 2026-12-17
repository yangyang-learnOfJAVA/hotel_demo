import request from '@/utils/request'
import type { ApiResult } from '@/types/api'

export function pingHealth() {
  return request.get<ApiResult<Record<string, string>>>('/health')
}
