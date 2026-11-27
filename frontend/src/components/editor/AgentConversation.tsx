import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useQueryClient } from '@tanstack/react-query'

import type { PlanStep, StepStatus, Turn } from '@/api/agent'
import { isTerminal } from '@/api/runs'
import Button from '@/components/ui/Button'
import ProgressBar from '@/components/ui/ProgressBar'
import { usePlanActions, useTurns, type PlanProgress } from '@/hooks/useAgent'
import { useRun } from '@/hooks/useRun'

const STEP_LABEL: Record<StepStatus, string> = {
  pending: '等待中',
  waiting: '待确认',
  queued: '排队中',
  running: '进行中',
  succeeded: '已完成',
  failed: '未完成',
  canceled: '已取消',
}

export default function AgentConversation({
  sessionId,
  pendingText,
  progress,
}: {
  sessionId: string
  pendingText?: string | null
  progress?: PlanProgress | null
}) {
  const { data: turns = [], isPending } = useTurns(sessionId)
  const end = useRef<HTMLDivElement>(null)
  const latest = turns.at(-1)

  useEffect(() => {
    end.current?.scrollIntoView({ block: 'end' })
  }, [
    turns.length,
    latest?.status,
    pendingText,
    progress?.phase,
    progress?.labels.length,
    progress?.thinking.length,
  ])

  if (isPending) {
    return <p className="text-faint min-h-0 flex-1 px-4 py-4 text-xs">加载中…</p>
  }

  if (turns.length === 0 && !pendingText) {
    return (
      <p className="text-faint min-h-0 flex-1 px-4 py-4 text-xs leading-relaxed">
        用一句话说明要怎么改，例如「水平翻转」或「去背景再调亮一点」。多步计划会先列出再执行。
      </p>
    )
  }

  return (
    <div className="min-h-0 flex-1 space-y-4 overflow-y-auto px-3 py-3">
      {turns.map((turn) => (
        <TurnBlock key={turn.id} turn={turn} sessionId={sessionId} />
      ))}
      {pendingText && <PendingTurn key={pendingText} text={pendingText} progress={progress} />}
      <div ref={end} />
    </div>
  )
}

/**
 * 已发出、还在规划的一轮：先把原话显示出来，再把服务端流式推送的
 * 阶段、模型输出和已识别的步骤展示出来，避免输入框清空后窗口一片空白。
 */
function PendingTurn({ text, progress }: { text: string; progress?: PlanProgress | null }) {
  const [seconds, setSeconds] = useState(0)

  useEffect(() => {
    const timer = window.setInterval(() => setSeconds((value) => value + 1), 1000)
    return () => window.clearInterval(timer)
  }, [])

  const phase =
    progress?.phase ?? (seconds < 8 ? '正在理解需求，规划步骤…' : '模型较慢，仍在规划…')
  const thinking = progress?.thinking ?? ''
  const labels = progress?.labels ?? []

  return (
    <div className="animate-pop space-y-2">
      <p className="bg-soft text-ink ml-6 rounded-[12px] px-3 py-2 text-xs leading-relaxed">
        {text}
      </p>

      {thinking && (
        <p className="border-line text-faint mr-6 max-h-40 overflow-y-auto border-l pl-2.5 text-[13px] leading-relaxed whitespace-pre-wrap break-words">
          {thinking}
        </p>
      )}

      {labels.length > 0 && (
        <ul aria-label="已识别的步骤" className="mr-6 space-y-1.5">
          {labels.map((label, index) => (
            <li
              key={`${index}-${label}`}
              className="text-muted flex items-center gap-1.5 text-xs leading-relaxed"
            >
              <StepMark status="queued" />
              <span className="min-w-0 break-words">{label}</span>
            </li>
          ))}
        </ul>
      )}

      <div
        role="status"
        aria-live="polite"
        className="text-muted mr-6 flex items-center gap-2 text-xs leading-relaxed"
      >
        <span
          aria-hidden
          className="border-line-strong mt-0.5 size-3 shrink-0 animate-spin rounded-full border-2 border-t-ink sm:mt-1"
        />
        <span className="min-w-0 flex-1 text-[13px]">{phase}</span>
        <span className="text-faint shrink-0 text-[13px] tabular-nums">{seconds}s</span>
      </div>
    </div>
  )
}

function TurnBlock({ turn, sessionId }: { turn: Turn; sessionId: string }) {
  const running = turn.status === 'running'
  const currentIndex = turn.steps.findIndex(
    (step) => step.status === 'running' || step.status === 'queued',
  )

  return (
    <div className="space-y-2">
      <p className="bg-soft text-ink ml-6 rounded-[12px] px-3 py-2 text-xs leading-relaxed">
        {turn.goal}
      </p>

      {turn.error ? (
        <p className="text-danger mr-6 text-xs leading-relaxed">{turn.error}</p>
      ) : (
        <p className="text-ink mr-6 text-xs leading-relaxed">{turn.reply}</p>
      )}

      {running && turn.steps.length > 0 && (
        <RunningLine current={currentIndex} total={turn.steps.length} />
      )}

      {turn.steps.map((step, index) => (
        <StepCard key={step.id} index={index + 1} step={step} sessionId={sessionId} />
      ))}

      <PlanActions turn={turn} sessionId={sessionId} />
    </div>
  )
}

/**
 * 执行状态行。只在 running 时挂载，计时自然从「开始执行」算起，
 * 不会把等待确认的时间也算进去。
 */
function RunningLine({ current, total }: { current: number; total: number }) {
  const [startedAt] = useState(() => Date.now())
  const [now, setNow] = useState(startedAt)

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [])

  const seconds = Math.floor((now - startedAt) / 1000)
  const label = current >= 0 ? `执行中 ${current + 1}/${total}` : '正在收尾'

  return (
    <p className="text-faint mr-6 text-[13px] leading-relaxed tabular-nums">
      {label} · {seconds}s
    </p>
  )
}

function PlanActions({ turn, sessionId }: { turn: Turn; sessionId: string }) {
  const actions = usePlanActions(sessionId)
  if (turn.status === 'queued') {
    return (
      <div className="mr-6 flex gap-1.5">
        <Action disabled={actions.busy} onClick={() => actions.confirm(turn.id)}>
          执行计划
        </Action>
        <Action disabled={actions.busy} onClick={() => actions.cancel(turn.id)}>
          取消
        </Action>
      </div>
    )
  }
  if (turn.status === 'running') {
    return (
      <div className="mr-6">
        <Action disabled={actions.busy} onClick={() => actions.cancel(turn.id)}>
          取消后续
        </Action>
      </div>
    )
  }
  if (turn.status === 'failed') {
    return (
      <div className="mr-6">
        <Action disabled={actions.busy} onClick={() => actions.retry(turn.id)}>
          重试失败步骤
        </Action>
      </div>
    )
  }
  return null
}

function Action({
  children,
  disabled,
  onClick,
}: {
  children: ReactNode
  disabled?: boolean
  onClick: () => void
}) {
  return (
    <Button variant="outline" size="sm" disabled={disabled} onClick={onClick}>
      {children}
    </Button>
  )
}

function StepCard({
  index,
  step,
  sessionId,
}: {
  index: number
  step: PlanStep
  sessionId: string
}) {
  const queryClient = useQueryClient()
  const { status, progress, stage, error } = useRun(step.run_id)
  const watched = useRef(false)
  const current = status ?? step.status
  const running = current === 'queued' || current === 'running'

  useEffect(() => {
    if (status === 'queued' || status === 'running') watched.current = true
    if (!watched.current || !status || !isTerminal(status)) return
    watched.current = false
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId] })
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId, 'history'] })
    void queryClient.invalidateQueries({ queryKey: ['session', sessionId, 'messages'] })
  }, [status, sessionId, queryClient])

  return (
    <div
      className={`border-line mr-6 rounded-[12px] border px-3 py-2 ${
        current === 'succeeded' ? 'opacity-80' : ''
      }`}
    >
      <div className="flex items-center justify-between gap-2">
        <span className="text-ink flex min-w-0 items-center gap-1.5 text-xs font-medium">
          <StepMark status={current} />
          <span className="truncate">
            {index}. {step.label}
          </span>
          {step.needs_approval && current === 'waiting' && (
            <span className="bg-soft text-ink ml-1.5 rounded-chip px-1 py-0.5 text-[13px]">
              需确认
            </span>
          )}
        </span>
        <span className="text-faint shrink-0 text-[13px] tabular-nums">
          {running ? `${progress}%` : STEP_LABEL[current]}
        </span>
      </div>

      {running && (
        <>
          <ProgressBar value={progress} className="mt-2 h-0.5 rounded-full" />
          <p className="text-faint mt-1.5 text-[13px]">{stage}</p>
        </>
      )}

      {error && <p className="text-danger mt-1.5 text-[13px] leading-relaxed">{error}</p>}
    </div>
  )
}

/**
 * 步骤前的状态标记：统一为描边圆环，中心符号区分状态，
 * 与右侧文字互为冗余，不靠颜色单独表达。
 */
function StepMark({ status }: { status: StepStatus }) {
  if (status === 'running') {
    return (
      <span
        aria-hidden
        className="border-line-strong size-4 shrink-0 animate-spin rounded-full border-2 border-t-ink"
      />
    )
  }

  const tone =
    status === 'failed'
      ? 'text-danger'
      : status === 'succeeded'
        ? 'text-ink'
        : status === 'waiting' || status === 'queued'
          ? 'text-muted'
          : 'text-faint'

  return (
    <svg viewBox="0 0 24 24" fill="none" className={`size-4 shrink-0 ${tone}`} aria-hidden>
      <circle cx="12" cy="12" r="8.5" stroke="currentColor" strokeWidth="2" opacity="0.8" />
      {status === 'succeeded' && (
        <path
          d="m8.2 12.3 2.5 2.5 5.1-5.6"
          stroke="currentColor"
          strokeWidth="2.2"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      )}
      {status === 'failed' && (
        <path
          d="m9 9 6 6M15 9l-6 6"
          stroke="currentColor"
          strokeWidth="2.2"
          strokeLinecap="round"
        />
      )}
      {status === 'canceled' && (
        <path d="M8.5 12h7" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" />
      )}
      {(status === 'waiting' || status === 'queued') && (
        <circle
          cx="12"
          cy="12"
          r="2.6"
          fill="currentColor"
          className={status === 'queued' ? 'animate-pulse' : ''}
        />
      )}
    </svg>
  )
}
