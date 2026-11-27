import { useMemo, useState, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'

import AssetLibrary from '@/components/AssetLibrary'
import ProgressBar from '@/components/ui/ProgressBar'
import type { Asset } from '@/api/assets'
import type { SessionDetail } from '@/api/sessions'
import { errorMessage } from '@/hooks/useAuth'
import { useAssetLibrary } from '@/hooks/useAssets'
import { useCreateSession, useExportPack, useSession, useSessionTools, useSessions } from '@/hooks/useSessions'
import { shortTitle } from '@/lib/format'
import {
  DELIVERY_RATIOS,
  KIND_LABELS,
  MARKETING_KINDS,
  defaultSelected,
  packable,
  ratioLabel,
} from '@/lib/marketing'
import { toast } from '@/stores/toasts'

// 营销图与投放尺寸属于教程第二版，后端还没有注册这两个工具。接入前先把入口置灰，
// 避免用户点击后只收到「未知的工具：generate_marketing」。
const TOOLS_READY = false

export default function MarketingPage() {
  const { sessionId = '' } = useParams()
  return sessionId ? <Workspace sessionId={sessionId} /> : <Picker />
}

function Picker() {
  const navigate = useNavigate()
  const { data: groups = [], isPending } = useAssetLibrary()
  const createSession = useCreateSession()

  const open = (id: string) => navigate(`/marketing/${id}`)

  return (
    <div className="mx-auto max-w-[1240px] px-7 py-8 min-[1600px]:px-10 min-[1600px]:py-10">
      <PageTitle />
      <h2 className="text-ink mb-3 text-lg font-semibold">选择会话</h2>
      {isPending ? (
        <p className="text-faint text-sm">加载中…</p>
      ) : groups.length === 0 ? (
        <p className="text-faint text-sm">
          还没有可导出的会话，先到
          <Link to="/create" className="text-ink mx-1 underline">
            创作
          </Link>
          打开一张图。
        </p>
      ) : (
        <AssetLibrary
          groups={groups}
          onOpenSession={open}
          onOpenAsset={(assetId) =>
            createSession.mutate(
              { current_asset_id: assetId },
              { onSuccess: (session) => open(session.id) },
            )
          }
        />
      )}
    </div>
  )
}

function Workspace({ sessionId }: { sessionId: string }) {
  const { data: session, isError } = useSession(sessionId)
  const tools = useSessionTools(sessionId)
  const pack = useExportPack(sessionId)
  const [copy, setCopy] = useState('')
  const [picked, setPicked] = useState<string[] | null>(null)

  const selected = useMemo(() => {
    if (!session) return []
    return picked ?? defaultSelected(session.assets, session.current_asset_id)
  }, [session, picked])

  if (!session) {
    return (
      <div className="flex h-full flex-col items-center justify-center px-8 text-center">
        <h1 className="text-ink text-lg font-semibold">{isError ? '会话不存在' : '加载中'}</h1>
        <p className="text-muted mt-1 text-sm">
          {isError ? '回到列表另选一个会话。' : '正在读取画布与素材'}
        </p>
        {isError && (
          <Link to="/marketing" className="text-ink mt-4 text-sm">
            返回导出物料
          </Link>
        )}
      </div>
    )
  }

  const current = session.assets.find((asset) => asset.id === session.current_asset_id)
  const items = session.assets.filter((asset) => packable(asset, session.current_asset_id))

  const toggle = (id: string) => {
    const next = new Set(selected)
    if (next.has(id)) next.delete(id)
    else next.add(id)
    setPicked([...next])
  }

  const toggleAll = () => {
    const ids = items.map((asset) => asset.id)
    setPicked(ids.every((id) => selected.includes(id)) ? [] : ids)
  }

  // 不传 ratios 是「一次三个尺寸」，传了则只跑该比例
  const deliveryRunning = (ratio?: string) =>
    tools.isRunning('prepare_delivery_sizes', (params) => {
      const ratios = params.ratios as string[] | undefined
      return ratio ? ratios?.[0] === ratio : !ratios
    })

  const download = () =>
    pack.mutate(selected, {
      onSuccess: ({ blob, filename }) => {
        const url = URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = filename
        link.click()
        URL.revokeObjectURL(url)
        toast(`已打包 ${selected.length} 张`)
      },
    })

  return (
    <div className="mx-auto max-w-[1240px] px-7 py-8 min-[1600px]:px-10 min-[1600px]:py-10">
      <PageTitle
        action={
          <Link
            to={`/editor/${sessionId}`}
            className="border-line text-muted hover:border-line-strong hover:text-ink flex shrink-0 items-center gap-2 rounded-[11px] border px-4 py-2 text-[13px] font-medium transition-colors"
          >
            ← 回编辑器
          </Link>
        }
      />

      <section className="glass mb-7 flex flex-wrap items-center gap-4 rounded-[18px] p-4">
        <div className="bg-canvas size-[68px] shrink-0 overflow-hidden rounded-[12px]">
          {current && <img src={current.url} alt="" className="size-full object-contain" />}
        </div>
        <div className="min-w-0 flex-1">
          <p className="text-ink truncate text-[15px] font-semibold" title={session.title}>
            {shortTitle(session.title, 32)}
          </p>
          <p className="text-faint mt-1 text-[13px] tabular-nums">
            画布 {session.document.width} × {session.document.height}
          </p>
        </div>
        <SessionSwitch currentId={sessionId} />
      </section>

      <section className="mb-8">
        <SectionHead
          title="四类营销图"
          hint="以当前画布为参考生成，结果进图片墙，不改画布。营销图生成即将上线。"
        />
        <input
          value={copy}
          onChange={(event) => setCopy(event.target.value)}
          disabled={!TOOLS_READY || tools.busy}
          placeholder="可选：海报文案或补充要求，例如「新品首发 限时 8 折」"
          className="border-line text-ink placeholder:text-faint focus:border-line-strong mb-4 w-full rounded-[11px] border bg-white/[0.03] px-4 py-2.5 text-sm outline-none transition-colors"
        />
        <div className="grid grid-cols-1 gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
          {MARKETING_KINDS.map((item) => (
            <KindCard
              key={item.id}
              kind={item.id}
              label={item.label}
              hint={item.hint}
              disabled={!TOOLS_READY || tools.busy}
              running={TOOLS_READY && tools.isRunning('generate_marketing', (params) => params.kind === item.id)}
              soon={!TOOLS_READY}
              onGenerate={() =>
                TOOLS_READY &&
                tools.invoke('generate_marketing', {
                  kind: item.id,
                  caption: copy.trim() || undefined,
                })
              }
            />
          ))}
        </div>
      </section>

      <section className="mb-8">
        <SectionHead
          title="投放尺寸"
          hint="扩到目标比例，主体不被裁切。默认一次出三个尺寸（即将上线，可先在编辑器用「扩图」）。"
        />
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            disabled={!TOOLS_READY || tools.busy}
            onClick={() => TOOLS_READY && tools.invoke('prepare_delivery_sizes')}
            className="bg-primary rounded-[11px] px-4 py-2.5 text-[13px] font-semibold text-[#0d0f11] transition-colors hover:bg-white disabled:opacity-40"
          >
            {TOOLS_READY ? (deliveryRunning() ? '生成中…' : '生成 1:1 / 4:5 / 9:16') : '即将上线'}
          </button>
          {DELIVERY_RATIOS.map((ratio) => (
            <button
              key={ratio.value}
              type="button"
              disabled={!TOOLS_READY || tools.busy}
              onClick={() => TOOLS_READY && tools.invoke('prepare_delivery_sizes', { ratios: [ratio.value] })}
              className="border-line text-muted hover:border-line-strong hover:text-ink rounded-[11px] border px-4 py-2.5 text-[13px] transition-colors disabled:opacity-40"
            >
              <span className="text-ink font-medium">{ratio.label}</span>
              <span className="text-faint ml-2">
                {TOOLS_READY && deliveryRunning(ratio.value) ? '生成中…' : ratio.size}
              </span>
            </button>
          ))}
        </div>
        {tools.busy && (
          <div className="mt-2.5">
            <p className="text-muted text-xs">
              {tools.pendingStage || '处理中'}
              {tools.pending ? ` · ${tools.pendingProgress}%` : ''}
            </p>
            {tools.pending && (
              <ProgressBar
                value={tools.pendingProgress}
                tone="brand"
                className="mt-1.5 h-0.5 w-48 rounded-full"
              />
            )}
          </div>
        )}
      </section>

      <PackList
        session={session}
        items={items}
        selected={selected}
        disabled={pack.isPending || tools.busy}
        packing={pack.isPending}
        onToggle={toggle}
        onToggleAll={toggleAll}
        onDownload={download}
        error={pack.isError ? errorMessage(pack.error) : null}
      />
    </div>
  )
}

function PageTitle({ action }: { action?: ReactNode }) {
  return (
    <header className="mb-7 flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
      <div>
        <h1 className="text-ink text-[32px] leading-tight font-semibold tracking-tight min-[1600px]:text-[38px]">
          导出物料
        </h1>
        <p className="text-muted mt-2 max-w-xl text-sm">
          从当前会话出四类营销图和投放尺寸，再打包下载。
        </p>
      </div>
      {action}
    </header>
  )
}

function SectionHead({ title, hint }: { title: string; hint: string }) {
  return (
    <div className="mb-3 flex flex-wrap items-baseline gap-x-3 gap-y-1">
      <h2 className="text-ink text-lg font-semibold">{title}</h2>
      <p className="text-faint text-[13px]">{hint}</p>
    </div>
  )
}

function SessionSwitch({ currentId }: { currentId: string }) {
  const navigate = useNavigate()
  const { data: sessions = [] } = useSessions()
  if (sessions.length < 2) return null
  return (
    <select
      value={currentId}
      onChange={(event) => navigate(`/marketing/${event.target.value}`)}
      className="border-line text-ink max-w-44 shrink-0 truncate rounded-[10px] border bg-paper px-3 py-2 text-[13px]"
      aria-label="切换会话"
    >
      {sessions.map((item) => (
        <option key={item.id} value={item.id}>
          {shortTitle(item.title)}
        </option>
      ))}
    </select>
  )
}

const KIND_ICONS: Record<string, string> = {
  product: 'M4 5.5h16v13H4v-13ZM4 14l4.4-4a2 2 0 0 1 2.7 0L20 16.4M15.5 8.5h.01',
  scene: 'M3.5 19.5 9 11l4 5.5 2.5-3 5 6M16.5 7.5h.01',
  model: 'M12 4.5a2.6 2.6 0 1 1 0 5.2 2.6 2.6 0 0 1 0-5.2ZM5.5 20c.8-3.8 3.4-5.8 6.5-5.8s5.7 2 6.5 5.8',
  poster: 'M5 4h14v16H5V4ZM8.5 9h7M8.5 12.5h7M8.5 16h4',
}

function KindCard({
  kind,
  label,
  hint,
  disabled,
  running,
  soon,
  onGenerate,
}: {
  kind: string
  label: string
  hint: string
  disabled: boolean
  running: boolean
  soon?: boolean
  onGenerate: () => void
}) {
  return (
    <div className="glass flex flex-col overflow-hidden rounded-[16px]">
      <div className="bg-soft relative h-[104px] overflow-hidden">
        <span className="absolute inset-0 grid place-items-center">
          <svg viewBox="0 0 24 24" fill="none" className="size-9 text-white/35" aria-hidden>
            <path
              d={KIND_ICONS[kind] ?? KIND_ICONS.product}
              stroke="currentColor"
              strokeWidth="1.4"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        </span>
      </div>
      <div className="flex flex-1 flex-col p-4">
        <div className="flex items-center justify-between gap-2">
          <p className="text-ink text-[15px] font-semibold">{label}</p>
          <button
            type="button"
            disabled={disabled}
            onClick={onGenerate}
            title={soon ? '营销图生成将在后续版本开放' : undefined}
            className="border-line text-ink hover:border-line-strong rounded-[8px] border px-3 py-1 text-[13px] font-medium transition-colors disabled:opacity-40"
          >
            {soon ? '即将上线' : running ? '生成中…' : '生成'}
          </button>
        </div>
        <p className="text-faint mt-1.5 flex-1 text-[13px] leading-relaxed">{hint}</p>
      </div>
    </div>
  )
}

function PackList({
  session,
  items,
  selected,
  disabled,
  packing,
  onToggle,
  onToggleAll,
  onDownload,
  error,
}: {
  session: SessionDetail
  items: Asset[]
  selected: string[]
  disabled: boolean
  packing: boolean
  onToggle: (id: string) => void
  onToggleAll: () => void
  onDownload: () => void
  error: string | null
}) {
  const allSelected = items.length > 0 && items.every((asset) => selected.includes(asset.id))

  return (
    <section>
      <div className="mb-3 flex flex-wrap items-end justify-between gap-3">
        <SectionHead title="打包下载" hint="勾选要进 ZIP 的图片，包内含 manifest.json。" />
        <div className="flex shrink-0 items-center gap-2">
          {items.length > 0 && (
            <button
              type="button"
              disabled={disabled}
              onClick={onToggleAll}
              className="border-line text-muted hover:border-line-strong hover:text-ink rounded-[10px] border px-3.5 py-2 text-[13px] font-medium transition-colors disabled:opacity-40"
            >
              {allSelected ? '取消全选' : '全选'}
            </button>
          )}
          <button
            type="button"
            disabled={disabled || selected.length === 0}
            onClick={onDownload}
            className="bg-primary rounded-[10px] px-4 py-2 text-[13px] font-semibold text-[#0d0f11] transition-colors hover:bg-white disabled:opacity-40"
          >
            {packing ? '处理中…' : `打包 ${selected.length} 张`}
          </button>
        </div>
      </div>
      {error && <p className="text-danger mb-2 text-xs">{error}</p>}
      {items.length === 0 ? (
        <p className="text-faint text-sm">
          还没有可打包的素材，
          <Link to={`/editor/${session.id}`} className="text-ink ml-1 underline">
            回编辑器生成或上传图片
          </Link>
          。
        </p>
      ) : (
        <ul className="grid grid-cols-2 gap-3.5 sm:grid-cols-3 lg:grid-cols-4 min-[1500px]:grid-cols-5">
          {items.map((asset) => {
            const active = selected.includes(asset.id)
            return (
              <li key={asset.id}>
                <button
                  type="button"
                  onClick={() => onToggle(asset.id)}
                  aria-pressed={active}
                  className={`w-full overflow-hidden rounded-[14px] border-2 text-left transition-colors ${
                    active
                      ? 'border-line-strong bg-soft'
                      : 'border-line bg-white/[0.02] hover:border-line-strong'
                  }`}
                >
                  <div className="bg-canvas/60 relative aspect-square">
                    <img src={asset.url} alt="" loading="lazy" className="size-full object-contain" />
                    <span
                      className={`absolute top-2 left-2 grid size-6 place-items-center rounded-full border-2 ${
                        active
                          ? 'border-line-strong bg-primary text-[#0d0f11]'
                          : 'border-white/70 bg-black/35 text-transparent'
                      }`}
                      aria-hidden
                    >
                      <CheckIcon />
                    </span>
                    <span className="absolute right-0 bottom-0 left-0 bg-black/65 py-1 text-center text-[13px] text-white/90 backdrop-blur-sm">
                      {KIND_LABELS[asset.kind]} · {ratioLabel(asset.width, asset.height)}
                    </span>
                  </div>
                  <p
                    className={`px-2.5 py-2 text-[13px] tabular-nums ${
                      active ? 'text-ink' : 'text-muted'
                    }`}
                  >
                    {asset.width} × {asset.height}
                    {asset.id === session.current_asset_id ? ' · 当前' : ''}
                  </p>
                </button>
              </li>
            )
          })}

          <li className="glass flex flex-col justify-center gap-2 rounded-[14px] p-4">
            <span className="text-muted bg-soft grid size-10 place-items-center rounded-[10px]">
              <svg viewBox="0 0 24 24" fill="none" className="size-5" aria-hidden>
                <path
                  d="M6 3h8l4 4v14H6V3ZM14 3v4h4"
                  stroke="currentColor"
                  strokeWidth="1.5"
                  strokeLinejoin="round"
                />
              </svg>
            </span>
            <p className="text-ink text-[13px] font-medium">物料包.zip</p>
            <p className="text-faint text-[13px]">{selected.length} 个文件 · manifest.json</p>
          </li>
        </ul>
      )}
    </section>
  )
}

function CheckIcon() {
  return (
    <svg viewBox="0 0 16 16" fill="none" className="size-3.5" aria-hidden>
      <path
        d="M3.5 8.2 6.4 11l6.1-6.5"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}
