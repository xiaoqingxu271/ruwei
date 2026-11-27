import { useState } from 'react'
import { Link, NavLink } from 'react-router-dom'

import AgentConversation from '@/components/editor/AgentConversation'
import MessageComposer from '@/components/editor/MessageComposer'
import Button from '@/components/ui/Button'
import { buttonClass } from '@/components/ui/buttonStyles'
import { useSendMessage, useTurns } from '@/hooks/useAgent'
import { useSessions } from '@/hooks/useSessions'
import { formatDateTime } from '@/lib/format'

export default function SessionSidebar({
  activeId,
  onCollapse,
}: {
  activeId: string
  onCollapse: () => void
}) {
  // 历史对话默认收起，尽量把纵向空间留给当前对话
  const [historyOpen, setHistoryOpen] = useState(false)

  return (
    <aside className="border-line/70 flex w-64 shrink-0 flex-col border-r bg-[#121416] min-[1360px]:w-72 min-[1800px]:w-80">
      <div className="border-line/70 flex items-center gap-1.5 border-b p-2.5">
        <Link
          to="/create"
          className={`${buttonClass({ variant: 'outline' })} flex-1 py-2 text-center text-sm`}
        >
          新对话
        </Link>
        <Button
          active={historyOpen}
          className="px-2.5 py-2"
          onClick={() => setHistoryOpen((open) => !open)}
        >
          历史
        </Button>
        <Button variant="icon" size="sm" title="收起对话，给画布留空间" onClick={onCollapse}>
          <PanelIcon />
        </Button>
      </div>

      {historyOpen && <SessionList activeId={activeId} />}

      {activeId ? (
        // key 让切换会话时清空发送中/流式进度，组件内无需再监听 sessionId
        <Conversation key={activeId} sessionId={activeId} />
      ) : (
        <p className="text-faint min-h-0 flex-1 px-4 py-4 text-xs leading-relaxed">
          打开一个历史对话，或回到创作页开始新的一张。
        </p>
      )}
    </aside>
  )
}

function Conversation({ sessionId }: { sessionId: string }) {
  const send = useSendMessage(sessionId)
  const { data: turns = [] } = useTurns(sessionId)
  const waitingApproval = turns.some((turn) => turn.status === 'queued')
  const planRunning = turns.some((turn) => turn.status === 'running')
  const planActive = waitingApproval || planRunning

  // 规划要等模型返回，先把这句话乐观地显示出来，否则几秒内窗口像卡住。
  // 服务端 turn 落库后 turns 会多一条，派生值自然收起，不需要额外清状态。
  const [pending, setPending] = useState<{ text: string; baseCount: number } | null>(null)
  const pendingText =
    pending && turns.length === pending.baseCount && !send.error ? pending.text : null

  const start = (text: string) => {
    setPending({ text, baseCount: turns.length })
    send.send(text)
  }

  return (
    <>
      <AgentConversation
        sessionId={sessionId}
        pendingText={pendingText}
        progress={send.progress}
      />
      <MessageComposer
        pending={send.pending || planActive}
        pendingLabel={
          send.pending || pendingText
            ? '思考中…'
            : waitingApproval
              ? '等待确认'
              : planRunning
                ? '执行中…'
                : '发送'
        }
        error={send.error}
        placeholder={
          waitingApproval
            ? '计划待确认：确认、取消后再发新指令'
            : planRunning
              ? '正在执行当前计划，可取消或等它结束后再发'
              : '说明要怎么改，例如：去背景再水平翻转。回车发送'
        }
        onSend={start}
      />
    </>
  )
}

function PanelIcon() {
  return (
    <svg width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden>
      <rect x="1.8" y="2.8" width="12.4" height="10.4" rx="2" stroke="currentColor" strokeWidth="1.3" />
      <path d="M6.2 3v10" stroke="currentColor" strokeWidth="1.3" />
    </svg>
  )
}

function SessionList({ activeId }: { activeId: string }) {
  const { data: sessions = [], isPending } = useSessions()

  if (isPending) {
    return <p className="text-faint border-line border-b px-4 py-3 text-xs">加载中…</p>
  }

  if (sessions.length === 0) {
    return <p className="text-faint border-line border-b px-4 py-3 text-xs">还没有会话</p>
  }

  return (
    <ul className="border-line scrollbar-slim animate-fade-in max-h-52 shrink-0 space-y-0.5 overflow-y-auto border-b p-2">
      {sessions.map((session) => (
        <li key={session.id}>
          <NavLink
            to={`/editor/${session.id}`}
            className={`rounded-chip block px-2.5 py-2 transition-colors duration-150 ${
              session.id === activeId
                ? 'bg-soft text-ink'
                : 'text-muted hover:bg-soft hover:text-ink'
            }`}
          >
            <span className="block truncate text-xs font-medium">{session.title}</span>
            <span className="text-faint block text-[13px] tabular-nums">
              {formatDateTime(session.updated_at)}
            </span>
          </NavLink>
        </li>
      ))}
    </ul>
  )
}
