import { useEffect, useMemo } from 'react'
import { Link, useParams } from 'react-router-dom'

import type { LayerDocument } from '@/api/sessions'
import CanvasHint from '@/components/editor/CanvasHint'
import CanvasStage from '@/components/editor/CanvasStage'
import EditorToolbar from '@/components/editor/EditorToolbar'
import ImageWall from '@/components/editor/ImageWall'
import LayerPanel from '@/components/editor/LayerPanel'
import SessionSidebar from '@/components/editor/SessionSidebar'
import Button from '@/components/ui/Button'
import ProgressBar from '@/components/ui/ProgressBar'
import { buttonClass } from '@/components/ui/buttonStyles'
import { useMountTransition } from '@/hooks/useMountTransition'
import { useSelection } from '@/hooks/useSelection'
import { usePatchSession, useSession, useSessionTools } from '@/hooks/useSessions'
import { ZOOM_STEP, useCanvasView } from '@/stores/canvasView'
import { useEditorUi } from '@/stores/editorUi'

// 与 index.css 的 slide-out 时长保持一致
const PANEL_EXIT_MS = 200

export default function EditorPage() {
  const { sessionId = '' } = useParams()
  const chatOpen = useEditorUi((state) => state.chatOpen)
  const setChatOpen = useEditorUi((state) => state.setChatOpen)

  return (
    // 编辑器自成一屏：不让工具条或画布把外层 main 撑出滚动条，否则画布会被滚出视口
    <div className="flex h-full overflow-hidden">
      {chatOpen ? (
        <SessionSidebar activeId={sessionId} onCollapse={() => setChatOpen(false)} />
      ) : (
        <ChatRail onExpand={() => setChatOpen(true)} />
      )}
      {sessionId ? (
        <Workspace sessionId={sessionId} />
      ) : (
        <Notice title="选择一个会话" hint="从左侧打开历史对话，或回到创作页开始新的一张。">
          <CreateLink />
        </Notice>
      )}
    </div>
  )
}

function Workspace({ sessionId }: { sessionId: string }) {
  const { data: session, isError } = useSession(sessionId)
  const patch = usePatchSession(sessionId)
  const tools = useSessionTools(sessionId)
  const picking = useSelection(sessionId, session?.revision ?? 0)

  const cropOpen = useEditorUi((state) => state.cropOpen)
  const compareOpen = useEditorUi((state) => state.compareOpen)
  const panel = useEditorUi((state) => state.panel)
  const selectMode = useEditorUi((state) => state.selectMode)
  const closeCrop = useEditorUi((state) => state.closeCrop)
  const setCompareOpen = useEditorUi((state) => state.setCompareOpen)
  const setSelectMode = useEditorUi((state) => state.setSelectMode)
  const setPanel = useEditorUi((state) => state.setPanel)
  const heldPanel = useMountTransition(panel, PANEL_EXIT_MS)

  const fit = useCanvasView((state) => state.fit)
  const stepZoom = useCanvasView((state) => state.stepZoom)
  const zoomTo = useCanvasView((state) => state.zoomTo)

  const urls = useMemo(
    () => new Map((session?.assets ?? []).map((asset) => [asset.id, asset.url])),
    [session?.assets],
  )

  useEffect(() => {
    if (!session) return
    const onKey = (event: KeyboardEvent) => {
      if (event.target instanceof HTMLInputElement || event.target instanceof HTMLTextAreaElement) {
        return
      }
      // Esc 一次只收一层，先退临时模式，都退完了才关右侧面板
      if (event.key === 'Escape') {
        if (cropOpen) closeCrop()
        else if (compareOpen) setCompareOpen(false)
        else if (selectMode) setSelectMode(null)
        else if (panel) setPanel(null)
        return
      }

      const meta = event.metaKey || event.ctrlKey
      if (meta && event.key.toLowerCase() === 'z') {
        event.preventDefault()
        if (event.repeat || tools.busy || picking.busy) return
        if (event.shiftKey) {
          if (picking.canRedo) picking.redo()
          else if (session.can_redo) tools.redo()
        } else if (picking.canUndo) {
          picking.undo()
        } else if (session.can_undo) {
          tools.undo()
        }
        return
      }
      if (meta && event.key.toLowerCase() === 'y') {
        event.preventDefault()
        if (event.repeat || tools.busy || picking.busy) return
        if (picking.canRedo) picking.redo()
        else if (session.can_redo) tools.redo()
        return
      }

      // 视图快捷键不带修饰键，避开浏览器自身的缩放
      if (meta || event.shiftKey || event.altKey) return
      if (event.key === '0') fit(session.document)
      else if (event.key === '1') zoomTo(1)
      else if (event.key === '=' || event.key === '+') stepZoom(ZOOM_STEP)
      else if (event.key === '-') stepZoom(1 / ZOOM_STEP)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [
    session,
    tools,
    picking,
    cropOpen,
    compareOpen,
    selectMode,
    panel,
    closeCrop,
    setCompareOpen,
    setSelectMode,
    setPanel,
    fit,
    stepZoom,
    zoomTo,
  ])

  if (!session) {
    return isError ? (
      <Notice title="会话不存在" hint="链接可能已失效，回到创作页新建一个。">
        <CreateLink />
      </Notice>
    ) : (
      <Notice title="加载中" hint="正在读取会话状态" />
    )
  }

  return (
    <>
      <div className="flex min-w-0 flex-1 flex-col">
        <EditorToolbar
          session={session}
          tools={tools}
          picking={picking}
          onRename={(title) => patch.mutate({ title })}
        />
        {tools.pending && (
          <ProgressBar value={tools.pendingProgress} tone="brand" className="h-0.5 shrink-0" />
        )}

        <div className="relative flex min-h-0 min-w-0 flex-1">
          <div className="relative min-h-0 min-w-0 flex-1">
            <CanvasStage
              document={session.document}
              previous={session.previous_document}
              urls={urls}
              selection={picking.selection}
              onPoint={picking.busy ? undefined : picking.addPoint}
              onStroke={picking.busy ? undefined : picking.addStroke}
              onMove={(layer_id, x, y) => tools.invoke('move_layer', { layer_id, x, y })}
              onScale={(layer_id, scale, x, y) =>
                tools.invoke('scale_layer', { layer_id, scale_x: scale, scale_y: scale, x, y })
              }
              onEditText={(layer_id, text) => tools.invoke('set_layer_text', { layer_id, text })}
            />
            <CanvasHint
              {...canvasHint({
                busy: tools.busy,
                pending: tools.pending,
                stage: tools.pendingStage,
                progress: tools.pendingProgress,
                cropOpen,
                compareOpen,
                selectMode,
                picking: picking.busy,
              })}
            />
            <CanvasZoom document={session.document} />
          </div>
          {heldPanel && (
            <div
              className={`shadow-panel w-64 shrink-0 max-[960px]:absolute max-[960px]:inset-y-0 max-[960px]:right-0 max-[960px]:z-20 min-[1360px]:w-72 min-[1800px]:w-80 ${
                heldPanel.exiting ? 'animate-slide-out' : 'animate-slide-in'
              }`}
            >
              <LayerPanel session={session} tools={tools} panel={heldPanel.value} />
            </div>
          )}
        </div>

        <ImageWall
          assets={session.assets}
          currentId={session.current_asset_id}
          disabled={patch.isPending || tools.busy}
          onPick={(current_asset_id) => patch.mutate({ current_asset_id })}
        />
      </div>
    </>
  )
}

/** 对话收起后留一条窄栏，小屏用户随时能把画布放大再点回来。 */
function ChatRail({ onExpand }: { onExpand: () => void }) {
  return (
    <aside className="border-line/70 flex w-10 shrink-0 flex-col items-center border-r bg-[#080b16]/85 py-2.5 backdrop-blur">
      <button
        type="button"
        onClick={onExpand}
        title="展开对话"
        aria-label="展开对话"
        className="text-muted hover:bg-soft hover:text-ink rounded-chip grid size-8 place-items-center transition-colors"
      >
        <svg width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden>
          <path
            d="M6 4.5 9.5 8 6 11.5"
            stroke="currentColor"
            strokeWidth="1.4"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
      </button>
    </aside>
  )
}

/** 缩放挪到画布右下角，顶栏只留高频工具，窄屏时不会把右侧操作挤出视野。 */
function CanvasZoom({ document }: { document: LayerDocument }) {
  const scale = useCanvasView((state) => state.scale)
  const fit = useCanvasView((state) => state.fit)
  const stepZoom = useCanvasView((state) => state.stepZoom)
  const zoomTo = useCanvasView((state) => state.zoomTo)

  return (
    <div className="border-line bg-paper/95 shadow-control absolute right-3 bottom-3 z-10 flex items-center gap-0.5 rounded-full border py-1 pr-1 pl-1.5 backdrop-blur">
      <Button variant="icon" size="sm" title="缩小 -" onClick={() => stepZoom(1 / ZOOM_STEP)}>
        －
      </Button>
      <Button
        size="sm"
        title="实际像素 · 按 1"
        className="w-12 tabular-nums"
        onClick={() => zoomTo(1)}
      >
        {Math.round(scale * 100)}%
      </Button>
      <Button variant="icon" size="sm" title="放大 +" onClick={() => stepZoom(ZOOM_STEP)}>
        ＋
      </Button>
      <span aria-hidden className="bg-line mx-0.5 h-4 w-px" />
      <Button size="sm" title="适应窗口 · 按 0，画布内双击同样生效" onClick={() => fit(document)}>
        适应
      </Button>
    </div>
  )
}

/** 提示按模式分组，这样切模式会重播一次入场，但进度百分比刷新不会。 */
function canvasHint({
  busy,
  pending,
  stage,
  progress,
  cropOpen,
  compareOpen,
  selectMode,
  picking,
}: {
  busy: boolean
  pending: boolean
  stage: string
  progress: number
  cropOpen: boolean
  compareOpen: boolean
  selectMode: 'point' | 'brush' | null
  picking: boolean
}) {
  // 撤销、重做没有任务进度，只说在忙
  if (busy) {
    return { mode: 'busy', text: pending ? `${stage || '处理中'} · ${progress}%` : '处理中' }
  }
  if (cropOpen) return { mode: 'crop', text: '拖动裁剪框，点确定应用 · Esc 取消' }
  if (compareOpen) return { mode: 'compare', text: '拖动画布上的圆点对比上一版 · Esc 退出' }
  if (selectMode === 'point') {
    return picking
      ? { mode: 'point-busy', text: '正在识别选区…' }
      : { mode: 'point', text: '点击物体建立选区，可连续点选 · Esc 退出' }
  }
  if (selectMode === 'brush') {
    return { mode: 'brush', text: '按住圈出要改的区域，松手即选中圈内 · Esc 退出' }
  }
  return { mode: 'idle', text: null }
}

function CreateLink() {
  return (
    <Link to="/create" className={`${buttonClass({ variant: 'solid' })} mt-5 px-4 py-2 text-sm`}>
      去创作
    </Link>
  )
}

function Notice({
  title,
  hint,
  children,
}: {
  title: string
  hint: string
  children?: React.ReactNode
}) {
  return (
    <div className="flex flex-1 flex-col items-center justify-center px-8 text-center">
      <h1 className="text-ink text-lg font-semibold">{title}</h1>
      <p className="text-muted mt-1 max-w-sm text-sm">{hint}</p>
      {children}
    </div>
  )
}
