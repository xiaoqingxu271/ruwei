import {
  Brush,
  Check,
  ChevronDown,
  Crop,
  Download,
  Expand,
  FlipHorizontal2,
  FlipVertical2,
  GitCompare,
  ImagePlus,
  Layers3,
  MousePointer2,
  Redo2,
  Replace,
  Scissors,
  SlidersHorizontal,
  Sparkles,
  Undo2,
  X,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { Link } from 'react-router-dom'

import type { SessionDetail } from '@/api/sessions'
import Button from '@/components/ui/Button'
import { buttonClass } from '@/components/ui/buttonStyles'
import type { SessionSelection } from '@/hooks/useSelection'
import type { SessionTools } from '@/hooks/useSessions'
import { useEditorUi, type CropRatio } from '@/stores/editorUi'

const CROP_RATIOS: { value: CropRatio; label: string }[] = [
  { value: 'free', label: '自由' },
  { value: '1:1', label: '1:1' },
  { value: '4:5', label: '4:5' },
  { value: '9:16', label: '9:16' },
  { value: '16:9', label: '16:9' },
]

export default function EditorToolbar({
  session,
  tools,
  picking,
  onRename,
}: {
  session: SessionDetail
  tools: SessionTools
  picking: SessionSelection
  onRename: (title: string) => void
}) {
  const ui = useEditorUi()
  const [moreOpen, setMoreOpen] = useState(false)
  const [menuPosition, setMenuPosition] = useState({ top: 64, left: 320 })
  const moreTriggerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!moreOpen) return
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMoreOpen(false)
    }
    const onViewportChange = () => setMoreOpen(false)
    window.addEventListener('keydown', onKey)
    window.addEventListener('resize', onViewportChange)
    window.addEventListener('scroll', onViewportChange, true)
    return () => {
      window.removeEventListener('keydown', onKey)
      window.removeEventListener('resize', onViewportChange)
      window.removeEventListener('scroll', onViewportChange, true)
    }
  }, [moreOpen])

  const running = (tool: string, match?: (params: Record<string, unknown>) => boolean) =>
    tools.isRunning(tool, match) ? tools.pendingProgress : null

  const confirmCrop = () => {
    if (!ui.cropRect) return
    tools.invoke('crop_canvas', {
      rect: {
        x: ui.cropRect.x / session.document.width,
        y: ui.cropRect.y / session.document.height,
        width: ui.cropRect.width / session.document.width,
        height: ui.cropRect.height / session.document.height,
      },
    })
    ui.closeCrop()
  }

  const closeMore = () => setMoreOpen(false)
  const toggleMore = () => {
    if (moreOpen) {
      setMoreOpen(false)
      return
    }
    const rect = moreTriggerRef.current?.getBoundingClientRect()
    if (rect) {
      setMenuPosition({
        top: rect.bottom + 8,
        left: Math.max(12, Math.min(rect.left, window.innerWidth - 252)),
      })
    }
    setMoreOpen(true)
  }

  return (
    <header className="border-line/70 relative z-30 flex shrink-0 flex-wrap items-center gap-x-2 gap-y-1 border-b bg-[#111310] px-3 py-2 min-[1500px]:h-14 min-[1500px]:flex-nowrap min-[1500px]:py-0">
      <div className="flex min-w-0 items-center gap-2">
        <TitleField value={session.title} onCommit={onRename} />
        <span className="text-faint hidden shrink-0 text-xs tabular-nums min-[1700px]:block">
          {session.document.width} × {session.document.height}
        </span>
      </div>

      <div className="scrollbar-none order-last flex w-full min-w-0 items-center gap-1 overflow-x-auto [&>*]:shrink-0 min-[1500px]:order-none min-[1500px]:w-auto min-[1500px]:flex-1">
        {ui.selectMode ? (
          <>
            <ToolButton
              icon={MousePointer2}
              active={ui.selectMode === 'point'}
              title="点击物体生成选区"
              onClick={() => ui.setSelectMode(ui.selectMode === 'point' ? null : 'point')}
            >
              点选
            </ToolButton>
            <ToolButton
              icon={Brush}
              active={ui.selectMode === 'brush'}
              title="涂抹出选区"
              onClick={() => ui.setSelectMode(ui.selectMode === 'brush' ? null : 'brush')}
            >
              笔刷
            </ToolButton>
            <Divider />
            <ToolButton
              icon={Scissors}
              disabled={tools.busy || picking.busy || !picking.selection}
              progress={running('erase_region')}
              title={picking.selection ? '消除选中区域' : '先点选或涂抹'}
              onClick={() =>
                tools.invoke('erase_region', {
                  mask_asset_id: picking.selection?.maskId,
                  revision: session.revision,
                  layer_id: ui.selectedLayerId,
                })
              }
            >
              消除
            </ToolButton>
            <ToolButton
              icon={Replace}
              disabled={!picking.selection}
              active={ui.panel === 'replace'}
              title={picking.selection ? '按描述替换选区' : '先点选或涂抹'}
              onClick={() => ui.setPanel(ui.panel === 'replace' ? null : 'replace')}
            >
              替换
            </ToolButton>
            <ToolButton
              icon={Layers3}
              disabled={tools.busy || picking.busy || !picking.selection}
              progress={running('promote_object_to_layer')}
              title={picking.selection ? '把选区提升为独立图层，可撤销' : '先点选或涂抹'}
              onClick={() =>
                tools.invoke('promote_object_to_layer', {
                  mask_asset_id: picking.selection?.maskId,
                  revision: session.revision,
                })
              }
            >
              成层
            </ToolButton>
            <Divider />
            <Button
              disabled={!picking.selection || picking.busy}
              title="清除当前选区"
              onClick={picking.clear}
            >
              清除
            </Button>
            <Button title="退出选择 Esc" onClick={() => ui.setSelectMode(null)}>
              <Check className="size-4" strokeWidth={1.8} />
              <span className="ml-1">完成</span>
            </Button>
          </>
        ) : ui.cropOpen ? (
          <>
            {CROP_RATIOS.map((item) => (
              <Button
                key={item.value}
                active={ui.cropRatio === item.value}
                title={item.value === 'free' ? '自由裁剪' : `按 ${item.label} 裁剪`}
                onClick={() => ui.setCropRatio(item.value, session.document)}
              >
                {item.label}
              </Button>
            ))}
            <Divider />
            <Button title="按当前框裁剪画布，可撤销" onClick={confirmCrop}>
              <Check className="size-4" strokeWidth={1.8} />
              <span className="ml-1">确定</span>
            </Button>
            <Button title="退出裁剪 Esc" onClick={ui.closeCrop}>
              <X className="size-4" strokeWidth={1.8} />
              <span className="ml-1">取消</span>
            </Button>
          </>
        ) : (
          <>
            <ToolButton
              icon={MousePointer2}
              disabled={tools.busy}
              title="点选物体建立选区"
              onClick={() => ui.setSelectMode('point')}
            >
              点选
            </ToolButton>
            <ToolButton
              icon={Brush}
              disabled={tools.busy}
              title="涂抹建立选区"
              onClick={() => ui.setSelectMode('brush')}
            >
              笔刷
            </ToolButton>
            <ToolButton
              icon={Crop}
              disabled={tools.busy}
              active={ui.cropOpen}
              title="按比例裁剪画布"
              onClick={() => ui.openCrop(session.document)}
            >
              裁剪
            </ToolButton>
            <Divider />
            <ToolButton
              icon={Scissors}
              disabled={tools.busy}
              progress={running('remove_background')}
              title="抠出主体，背景变透明"
              onClick={() => tools.invoke('remove_background', { layer_id: ui.selectedLayerId })}
            >
              去背景
            </ToolButton>
            <ToolButton
              icon={ImagePlus}
              disabled={tools.busy}
              active={ui.panel === 'background'}
              title="按描述替换背景"
              onClick={() => ui.setPanel(ui.panel === 'background' ? null : 'background')}
            >
              换背景
            </ToolButton>
            <ToolButton
              icon={SlidersHorizontal}
              disabled={tools.busy}
              active={ui.panel === 'adjust'}
              title="调整亮度、对比度和色彩"
              onClick={() => ui.setPanel(ui.panel === 'adjust' ? null : 'adjust')}
            >
              调色
            </ToolButton>
            <div className="relative" ref={moreTriggerRef}>
              <Button
                active={moreOpen || ui.panel === 'expand'}
                title="更多编辑工具"
                onClick={toggleMore}
                aria-haspopup="menu"
                aria-expanded={moreOpen}
              >
                <span className="flex items-center gap-1">
                  更多
                  <ChevronDown className={`size-3.5 transition-transform ${moreOpen ? 'rotate-180' : ''}`} />
                </span>
              </Button>
              {moreOpen && createPortal(
                <>
                  <button
                    type="button"
                    aria-label="关闭更多工具"
                    tabIndex={-1}
                    onClick={closeMore}
                    className="fixed inset-0 z-[80] cursor-default"
                  />
                  <div
                    role="menu"
                    aria-label="更多编辑工具"
                    style={{ top: menuPosition.top, left: menuPosition.left }}
                    className="border-line bg-paper shadow-panel fixed z-[90] w-60 rounded-[14px] border p-1.5"
                  >
                    <MenuItem
                      icon={FlipHorizontal2}
                      label="水平翻转"
                      disabled={tools.busy}
                      progress={running('flip_layer', (params) => params.direction === 'horizontal')}
                      onClick={() => {
                        closeMore()
                        tools.invoke('flip_layer', {
                          direction: 'horizontal',
                          layer_id: ui.selectedLayerId,
                        })
                      }}
                    />
                    <MenuItem
                      icon={FlipVertical2}
                      label="垂直翻转"
                      disabled={tools.busy}
                      progress={running('flip_layer', (params) => params.direction === 'vertical')}
                      onClick={() => {
                        closeMore()
                        tools.invoke('flip_layer', {
                          direction: 'vertical',
                          layer_id: ui.selectedLayerId,
                        })
                      }}
                    />
                    <MenuItem
                      icon={Expand}
                      label="扩图"
                      active={ui.panel === 'expand'}
                      disabled={tools.busy}
                      onClick={() => {
                        closeMore()
                        ui.setPanel(ui.panel === 'expand' ? null : 'expand')
                      }}
                    />
                    <MenuItem
                      icon={Sparkles}
                      label="超分"
                      disabled={tools.busy}
                      progress={running('upscale_image')}
                      onClick={() => {
                        closeMore()
                        tools.invoke('upscale_image', { scale: 2 })
                      }}
                    />
                    <MenuItem
                      icon={Layers3}
                      label="一键拆层"
                      disabled={tools.busy}
                      progress={running('split_layers')}
                      onClick={() => {
                        closeMore()
                        tools.invoke('split_layers', { include_text: ui.splitIncludeText })
                      }}
                    />
                  </div>
                </>,
                document.body,
              )}
            </div>
          </>
        )}
      </div>

      <div className="ml-auto flex shrink-0 items-center gap-0.5">
        <Button
          variant="icon"
          disabled={tools.busy || picking.busy || !(picking.canUndo || session.can_undo)}
          title={picking.canUndo ? '撤销选区 Ctrl+Z' : session.can_undo ? '撤销上一步 Ctrl+Z' : '没有可撤销的操作'}
          onClick={() => (picking.canUndo ? picking.undo() : tools.undo())}
        >
          <Undo2 className="size-4" strokeWidth={1.8} />
        </Button>
        <Button
          variant="icon"
          disabled={tools.busy || picking.busy || !(picking.canRedo || session.can_redo)}
          title={picking.canRedo ? '重做选区 Ctrl+Shift+Z' : session.can_redo ? '重做 Ctrl+Y' : '没有可重做的操作'}
          onClick={() => (picking.canRedo ? picking.redo() : tools.redo())}
        >
          <Redo2 className="size-4" strokeWidth={1.8} />
        </Button>
        <Button
          variant="icon"
          active={ui.compareOpen}
          disabled={!session.previous_document}
          title={session.previous_document ? '与上一版对比' : '还没有上一版'}
          onClick={() => ui.setCompareOpen(!ui.compareOpen)}
        >
          <GitCompare className="size-4" strokeWidth={1.8} />
        </Button>
        <Divider />
        <Link
          to={`/marketing/${session.id}`}
          title="导出营销图和投放尺寸"
          className={`${buttonClass({ variant: 'solid', size: 'sm' })} flex items-center gap-1.5 text-[#15180f]`}
        >
          <Download className="size-4" strokeWidth={1.8} />
          导出
        </Link>
        <Button
          variant="icon"
          active={ui.panel === 'layers'}
          title="图层、变换和编辑记录"
          onClick={() => ui.setPanel(ui.panel === 'layers' ? null : 'layers')}
        >
          <Layers3 className="size-4" strokeWidth={1.8} />
        </Button>
      </div>
    </header>
  )
}

function ToolButton({
  icon: Icon,
  children,
  title,
  onClick,
  disabled,
  active,
  progress,
}: {
  icon: LucideIcon
  children: string
  title: string
  onClick: () => void
  disabled?: boolean
  active?: boolean
  progress?: number | null
}) {
  return (
    <Button title={title} onClick={onClick} disabled={disabled} active={active} progress={progress}>
      <span className="flex items-center gap-1.5">
        <Icon className="size-4 shrink-0" strokeWidth={1.7} />
        {children}
      </span>
    </Button>
  )
}

function MenuItem({
  icon: Icon,
  label,
  onClick,
  disabled,
  active,
  progress,
}: {
  icon: LucideIcon
  label: string
  onClick: () => void
  disabled?: boolean
  active?: boolean
  progress?: number | null
}) {
  return (
    <button
      type="button"
      role="menuitem"
      disabled={disabled}
      onClick={onClick}
      className={`relative flex w-full items-center gap-3 overflow-hidden rounded-[9px] px-3 py-2.5 text-left text-[13px] transition-colors disabled:cursor-not-allowed disabled:opacity-40 ${
        active ? 'bg-brand-soft text-brand' : 'text-muted hover:bg-soft hover:text-ink'
      }`}
    >
      <Icon className="size-4 shrink-0" strokeWidth={1.7} />
      <span>{label}</span>
      {progress !== null && progress !== undefined && (
        <span className="ml-auto text-[12px] tabular-nums">{Math.round(progress)}%</span>
      )}
    </button>
  )
}

function Divider() {
  return <span aria-hidden className="bg-line mx-0.5 h-5 w-px shrink-0" />
}

function TitleField({ value, onCommit }: { value: string; onCommit: (title: string) => void }) {
  const [draft, setDraft] = useState<string | null>(null)

  const commit = () => {
    const next = draft?.trim()
    setDraft(null)
    if (next && next !== value) onCommit(next)
  }

  return (
    <input
      value={draft ?? value}
      onChange={(event) => setDraft(event.target.value)}
      onBlur={commit}
      onKeyDown={(event) => {
        if (event.key === 'Enter') event.currentTarget.blur()
        if (event.key === 'Escape') setDraft(null)
      }}
      aria-label="会话标题"
      className="text-ink hover:bg-soft focus:bg-soft focus:ring-brand/40 rounded-chip w-28 shrink-0 px-2 py-1.5 text-sm font-medium outline-none transition-colors focus:ring-1 min-[1500px]:w-40"
    />
  )
}
