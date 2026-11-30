import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { isTerminal, runsApi, type GenerateInput, type Run, type RunStatus } from '@/api/runs'
import { errorMessage } from '@/hooks/useAuth'
import { useSmoothedProgress } from '@/hooks/useSmoothedProgress'
import { toast } from '@/stores/toasts'

type Progress = Pick<Run, 'id' | 'tool' | 'status' | 'progress' | 'stage' | 'error' | 'result'>

const runKey = (id: string) => ['run', id]

export function useGenerate() {
  return useMutation({ mutationFn: (input: GenerateInput) => runsApi.generate(input) })
}

/** 取消排队/执行中的任务；终态任务由服务端原样返回，重复点击不会报错。 */
export function useCancelRun(runId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => runsApi.cancel(runId),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: runKey(runId) }),
    onError: (error) => toast(errorMessage(error), 'danger'),
  })
}

/**
 * 合并两个进度来源：SSE 提供实时状态，快照接口提供候选图与刷新后的恢复能力。
 */
export function useRun(runId: string | null) {
  const queryClient = useQueryClient()
  const [live, setLive] = useState<Progress | null>(null)
  // SSE 断开后改走轮询，保证任务终态仍然能落到界面（否则进度会停在最后一帧）。
  // 记录发生断线的任务 id，切换任务后自然不会命中，免去在 effect 里重置状态。
  const [pollingRunId, setPollingRunId] = useState<string | null>(null)

  const snapshot = useQuery({
    queryKey: runKey(runId ?? ''),
    queryFn: () => runsApi.get(runId as string),
    enabled: Boolean(runId),
  })

  const snapshotStatus = snapshot.data?.status
  const polling = pollingRunId === runId

  useEffect(() => {
    // 已结束的任务不必再挂 SSE，否则重连会反复打快照、刷新签名 URL
    if (!runId || (snapshotStatus && isTerminal(snapshotStatus))) return

    const source = new EventSource(`/events/runs/${runId}`)
    source.onmessage = (event) => {
      const payload = JSON.parse(event.data) as Progress
      setLive(payload)
      if (isTerminal(payload.status)) {
        source.close()
        void queryClient.invalidateQueries({ queryKey: runKey(runId) })
      }
    }
    source.onerror = () => {
      // 服务端主动关闭或网络中断：停止无意义的重连，改由快照轮询收尾
      source.close()
      setPollingRunId(runId)
    }

    return () => source.close()
  }, [runId, snapshotStatus, queryClient])

  useEffect(() => {
    if (!runId || !polling) return
    if (snapshotStatus && isTerminal(snapshotStatus)) return

    const timer = window.setInterval(() => {
      void queryClient.invalidateQueries({ queryKey: runKey(runId) })
    }, 2000)
    return () => window.clearInterval(timer)
  }, [runId, polling, snapshotStatus, queryClient])

  const run = snapshot.data
  // 切换任务后旧连接的残留帧不应影响新任务；轮询拿到终态时以快照为准，
  // 避免断线前最后一帧的 running 把终态盖住。
  const snapshotTerminal = Boolean(run && isTerminal(run.status))
  const current = live?.id === runId && !snapshotTerminal ? live : null
  const status: RunStatus | undefined = current?.status ?? run?.status
  const reported = current?.progress ?? run?.progress ?? 0
  const progress = useSmoothedProgress({
    reported,
    status,
    tool: current?.tool ?? run?.tool,
    token: runId,
  })

  return {
    status,
    progress,
    stage: current?.stage ?? run?.stage ?? '',
    error: current?.error ?? run?.error ?? null,
    prompt: run?.prompt ?? null,
    candidates: run?.candidates ?? [],
    result: current?.result ?? run?.result ?? {},
    isLoading: snapshot.isPending,
    notFound: snapshot.isError,
  }
}
