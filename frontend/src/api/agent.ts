import { api, apiError } from '@/api/client'
import type { RunStatus } from '@/api/runs'

export type StepStatus =
  | 'pending'
  | 'waiting'
  | 'queued'
  | 'running'
  | 'succeeded'
  | 'failed'
  | 'canceled'

export type PlanStep = {
  id: string
  tool: string
  label: string
  depends_on: string[]
  run_id: string | null
  status: StepStatus
  needs_approval: boolean
}

export type Turn = {
  id: string
  revision: number
  goal: string
  reply: string
  status: RunStatus
  error: string | null
  created_at: string
  steps: PlanStep[]
}

/** 规划过程中服务端推送的事件；最后一条一定是 turn 或 error。 */
export type AgentStreamEvent =
  | { type: 'phase'; text: string }
  | { type: 'thinking'; text: string }
  | { type: 'step'; tool: string; label: string }
  | { type: 'turn'; turn: Turn }
  | { type: 'error'; message: string }

function toEvent(name: string, payload: unknown): AgentStreamEvent | null {
  if (!payload || typeof payload !== 'object') return null
  const value = payload as Record<string, unknown>

  if (name === 'phase' && typeof value.text === 'string') {
    return { type: 'phase', text: value.text }
  }
  if (name === 'thinking' && typeof value.text === 'string') {
    return { type: 'thinking', text: value.text }
  }
  if (name === 'step' && typeof value.tool === 'string' && typeof value.label === 'string') {
    return { type: 'step', tool: value.tool, label: value.label }
  }
  if (name === 'turn') {
    return { type: 'turn', turn: payload as Turn }
  }
  if (name === 'error') {
    return {
      type: 'error',
      message: typeof value.message === 'string' ? value.message : '规划失败，请稍后重试',
    }
  }
  return null
}

function dispatchFrame(frame: string, onEvent: (event: AgentStreamEvent) => void) {
  let name = 'message'
  const data: string[] = []

  for (const line of frame.split('\n')) {
    if (!line || line.startsWith(':')) continue
    const colon = line.indexOf(':')
    const field = colon < 0 ? line : line.slice(0, colon)
    let value = colon < 0 ? '' : line.slice(colon + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'event') name = value
    else if (field === 'data') data.push(value)
  }

  if (data.length === 0) return
  let payload: unknown
  try {
    payload = JSON.parse(data.join('\n'))
  } catch {
    return
  }
  const event = toEvent(name, payload)
  if (event) onEvent(event)
}

/**
 * 发送指令并读取 SSE 响应。EventSource 不能带 POST 请求体，
 * 所以用 fetch 的流式 body 自己解析事件帧。
 */
export async function streamMessage(
  sessionId: string,
  text: string,
  onEvent: (event: AgentStreamEvent) => void,
  signal: AbortSignal,
): Promise<void> {
  const response = await fetch(`/api/sessions/${sessionId}/messages/stream`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ text }),
    signal,
  })
  if (!response.ok) throw await apiError(response, '发送失败')
  if (!response.body) throw new Error('当前浏览器不支持流式响应')

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break
      buffer = (buffer + decoder.decode(value, { stream: true })).replace(/\r\n/g, '\n')
      let boundary = buffer.indexOf('\n\n')
      while (boundary >= 0) {
        dispatchFrame(buffer.slice(0, boundary), onEvent)
        buffer = buffer.slice(boundary + 2)
        boundary = buffer.indexOf('\n\n')
      }
    }
    buffer += decoder.decode()
    if (buffer.trim()) dispatchFrame(buffer, onEvent)
  } finally {
    reader.releaseLock()
  }
}

export const agentApi = {
  turns: (sessionId: string) => api.get<Turn[]>(`/sessions/${sessionId}/messages`),
  send: (sessionId: string, text: string) =>
    api.post<Turn>(`/sessions/${sessionId}/messages`, { text }),
  streamMessage,
  confirm: (sessionId: string, turnId: string) =>
    api.post<Turn>(`/sessions/${sessionId}/messages/${turnId}/confirm`),
  cancel: (sessionId: string, turnId: string) =>
    api.post<Turn>(`/sessions/${sessionId}/messages/${turnId}/cancel`),
  retry: (sessionId: string, turnId: string) =>
    api.post<Turn>(`/sessions/${sessionId}/messages/${turnId}/retry`),
}
