import type { Asset } from '@/api/assets'
import { api, apiError } from '@/api/client'
import type { Run } from '@/api/runs'
import type { BatchOp } from '@/lib/batch'

export type BatchItem = {
  source: Asset
  status: 'pending' | 'running' | 'succeeded' | 'failed'
  error: string | null
  outputs: Asset[]
}

export type Batch = {
  run: Run
  items: BatchItem[]
  created_at: string
}

export type BatchInput = {
  asset_ids: string[]
  operations: BatchOp[]
  formats: Array<'png' | 'jpg'>
}

export const batchesApi = {
  create: (input: BatchInput) => api.post<Run>('/batches', input),
  list: () => api.get<Batch[]>('/batches'),
  get: (id: string) => api.get<Batch>(`/batches/${id}`),
  /** 下载前预检：失败在页面内提示，避免浏览器直接导航到一段 JSON 错误。 */
  preflight: async (id: string) => {
    const response = await fetch(`/api/batches/${id}/export/preflight`)
    if (!response.ok) throw await apiError(response, '打包失败')
  },
  /** 交给浏览器原生下载：ZIP 由服务端流式写出并直接落盘，整个包不进页面内存。 */
  export: (id: string) => {
    const link = document.createElement('a')
    link.href = `/api/batches/${id}/export`
    link.rel = 'noopener'
    document.body.appendChild(link)
    link.click()
    link.remove()
  },
}
