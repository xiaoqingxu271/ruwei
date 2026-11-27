import { useEffect, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { agentApi, type Turn } from '@/api/agent'
import { isTerminal } from '@/api/runs'
import { errorMessage } from '@/hooks/useAuth'

const turnsKey = (sessionId: string) => ['session', sessionId, 'messages']

function useRefreshTurn(sessionId: string) {
  const queryClient = useQueryClient()
  return () => {
    void queryClient.invalidateQueries({ queryKey: turnsKey(sessionId) })
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId] })
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId, 'history'] })
  }
}

export function useTurns(sessionId: string) {
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: turnsKey(sessionId),
    queryFn: () => agentApi.turns(sessionId),
    // 第一步 SSE 结束时下一步可能还没写进计划，整轮 running 时接着拉，避免卡片停在「等待中」
    refetchInterval: (current) =>
      current.state.data?.at(-1)?.status === 'running' ? 800 : false,
  })

  const latest = query.data?.at(-1)?.status
  const previous = useRef(latest)
  useEffect(() => {
    const wasRunning = previous.current === 'running'
    previous.current = latest
    if (!wasRunning || !latest || !isTerminal(latest)) return
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId] })
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId, 'history'] })
  }, [latest, sessionId, queryClient])

  useEffect(() => {
    previous.current = undefined
  }, [sessionId])

  return query
}

export type PlanProgress = {
  phase: string | null
  thinking: string
  labels: string[]
}

const INITIAL_PHASE = '正在理解需求，规划步骤…'
// 思考过程只保留尾部，避免长推理把会话窗口撑满
const MAX_THINKING = 2000

export function useSendMessage(sessionId: string) {
  const queryClient = useQueryClient()
  const refresh = useRefreshTurn(sessionId)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [progress, setProgress] = useState<PlanProgress | null>(null)
  const abort = useRef<AbortController | null>(null)

  useEffect(() => {
    return () => abort.current?.abort()
  }, [])

  const send = (text: string) => {
    abort.current?.abort()
    const controller = new AbortController()
    abort.current = controller
    setPending(true)
    setError(null)
    setProgress({ phase: INITIAL_PHASE, thinking: '', labels: [] })

    void agentApi
      .streamMessage(
        sessionId,
        text,
        (event) => {
          if (event.type === 'turn') {
            queryClient.setQueryData<Turn[]>(turnsKey(sessionId), (current = []) => [
              ...current.filter((turn) => turn.id !== event.turn.id),
              event.turn,
            ])
            return
          }
          if (event.type === 'error') {
            setError(event.message)
            return
          }
          setProgress((current) => {
            if (!current) return current
            if (event.type === 'phase') return { ...current, phase: event.text }
            if (event.type === 'thinking') {
              return {
                ...current,
                thinking: (current.thinking + event.text).slice(-MAX_THINKING),
              }
            }
            return { ...current, labels: [...current.labels, event.label] }
          })
        },
        controller.signal,
      )
      .catch((reason: unknown) => {
        if (controller.signal.aborted) return
        setError(errorMessage(reason))
      })
      .finally(() => {
        if (abort.current !== controller) return
        abort.current = null
        setPending(false)
        setProgress(null)
        refresh()
      })
  }

  return { send, pending, error, progress }
}

export function usePlanActions(sessionId: string) {
  const refresh = useRefreshTurn(sessionId)
  const confirm = useMutation({
    mutationFn: (turnId: string) => agentApi.confirm(sessionId, turnId),
    onSuccess: refresh,
  })
  const cancel = useMutation({
    mutationFn: (turnId: string) => agentApi.cancel(sessionId, turnId),
    onSuccess: refresh,
  })
  const retry = useMutation({
    mutationFn: (turnId: string) => agentApi.retry(sessionId, turnId),
    onSuccess: refresh,
  })
  return {
    confirm: (turnId: string) => confirm.mutate(turnId),
    cancel: (turnId: string) => cancel.mutate(turnId),
    retry: (turnId: string) => retry.mutate(turnId),
    busy: confirm.isPending || cancel.isPending || retry.isPending,
  }
}
