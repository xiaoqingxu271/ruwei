import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'

import type { Asset } from '@/api/assets'
import { isTerminal } from '@/api/runs'
import ImageDropzone from '@/components/ImageDropzone'
import { useCreateBatch, useBatch, useBatches, useExportBatch } from '@/hooks/useBatch'
import { errorMessage } from '@/hooks/useAuth'
import { useCancelRun } from '@/hooks/useRun'
import { useAssetLibrary, useUploadAsset } from '@/hooks/useAssets'
import { formatDateTime } from '@/lib/format'
import {
  EMPTY_DRAFT,
  EXPAND_RATIOS,
  type BatchDraft,
  type BatchTool,
  draftReady,
  operationsOf,
} from '@/lib/batch'

const MAX_IMAGES = 20

const BG_PRESETS = [
  { label: '浅木桌面', prompt: '浅木色桌面，晨光从左侧照入' },
  { label: '纯白影棚', prompt: '纯白影棚背景，柔和顶光' },
  { label: '暖调客厅', prompt: '暖色调客厅，午后阳光，浅景深' },
  { label: '海边石滩', prompt: '海边石滩，自然光，远处海面虚化' },
]

export default function BatchPage() {
  const { runId = '' } = useParams()
  return runId ? <Watch runId={runId} /> : <Compose />
}

function Compose() {
  const navigate = useNavigate()
  const create = useCreateBatch()
  const upload = useUploadAsset()
  const { data: groups = [] } = useAssetLibrary()
  const { data: history = [] } = useBatches()
  const [assets, setAssets] = useState<Asset[]>([])
  const [draft, setDraft] = useState<BatchDraft>(EMPTY_DRAFT)
  const blocked = draftReady(draft, assets.length)

  const add = (asset: Asset) =>
    setAssets((current) =>
      current.some((item) => item.id === asset.id) || current.length >= MAX_IMAGES
        ? current
        : [...current, asset],
    )

  const start = () => {
    if (blocked) return
    create.mutate(
      {
        asset_ids: assets.map((asset) => asset.id),
        operations: operationsOf(draft),
        formats: draft.formats,
      },
      { onSuccess: (run) => navigate(`/batch/${run.id}`) },
    )
  }

  return (
    <div className="mx-auto max-w-[1400px] px-7 py-8 min-[1600px]:px-10 min-[1600px]:py-10">
      <header className="mb-7">
        <h1 className="text-ink flex items-center gap-3 text-[32px] leading-tight font-semibold tracking-tight min-[1600px]:text-[38px]">
          批量
          <span className="text-faint text-[15px] font-medium">高效处理，释放创造力</span>
        </h1>
        <p className="text-muted mt-2 max-w-2xl text-sm">
          对多张图走同一套像素处理：去背景、换背景、调色、超分、扩图。处理完可一次打包下载，
          结果同时进入素材库，可继续编辑。
        </p>
      </header>

      <div className="grid items-start gap-6 min-[1280px]:grid-cols-[360px_minmax(0,1fr)]">
        <section className="glass rounded-[18px] p-4">
          <SectionTitle index="1" title="选择图片" />

          <ImageDropzone
            multiple
            compact
            disabled={upload.isPending || assets.length >= MAX_IMAGES}
            hint={`JPG / PNG / WebP，最多 ${MAX_IMAGES} 张`}
            onFile={(file) => upload.mutate(file, { onSuccess: add })}
          />

          {assets.length > 0 && (
            <ul className="mt-3 flex flex-wrap gap-2">
              {assets.map((asset) => (
                <li key={asset.id} className="relative">
                  <img
                    src={asset.url}
                    alt=""
                    className="border-line size-[74px] rounded-[10px] border object-cover"
                  />
                  <button
                    type="button"
                    onClick={() => setAssets((current) => current.filter((item) => item.id !== asset.id))}
                    className="text-ink absolute -top-1.5 -right-1.5 grid size-5 place-items-center rounded-full bg-black/75 text-[13px] backdrop-blur"
                    aria-label="移除"
                  >
                    ×
                  </button>
                </li>
              ))}
            </ul>
          )}

          {groups.length > 0 && (
            <div className="mt-4">
              <p className="text-faint mb-2 text-[13px]">从历史素材添加</p>
              <ul className="flex flex-wrap gap-2">
                {groups.flatMap((group) => group.assets).slice(0, 12).map((asset) => (
                  <li key={asset.id}>
                    <button type="button" onClick={() => add(asset)} className="block">
                      <img
                        src={asset.url}
                        alt=""
                        className="border-line hover:border-line-strong size-[52px] rounded-[9px] border object-cover transition-colors"
                      />
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          )}

          {blocked && <p className="text-faint mt-3 text-[13px]">{blocked}</p>}
          {create.isError && (
            <p className="text-danger mt-3 text-[13px]">{errorMessage(create.error)}</p>
          )}
        </section>

        <section className="min-w-0">
          <SectionTitle index="2" title="处理步骤" />

          <Pipeline draft={draft} onChange={setDraft} firstAsset={assets[0]} />

          <div className="glass mt-4 flex flex-wrap items-center justify-between gap-3 rounded-[14px] px-4 py-3">
            <div className="flex items-center gap-3">
              <span className="text-muted text-[13px]">导出格式</span>
              {(['png', 'jpg'] as const).map((fmt) => (
                <FormatChip
                  key={fmt}
                  active={draft.formats.includes(fmt)}
                  label={fmt.toUpperCase()}
                  onClick={() => {
                    const formats = draft.formats.includes(fmt)
                      ? draft.formats.filter((item) => item !== fmt)
                      : [...draft.formats, fmt]
                    setDraft({ ...draft, formats })
                  }}
                />
              ))}
            </div>
            <p className="text-faint text-[13px]">
              {draft.formats.length === 1
                ? `${draft.formats[0].toUpperCase()} ${
                    draft.formats[0] === 'png' ? '无损画质，适合后续编辑' : '体积更小，适合直接投放'
                  }`
                : '同时输出两种格式'}
            </p>
          </div>

          <button
            type="button"
            disabled={Boolean(blocked) || create.isPending}
            onClick={start}
            className="bg-primary mt-4 flex w-full items-center justify-center gap-2 rounded-[12px] py-3.5 text-[15px] font-semibold text-[#0d0f11] transition-colors duration-150 hover:bg-white active:scale-[0.995] disabled:cursor-not-allowed disabled:opacity-40 disabled:active:scale-100"
          >
            {create.isPending ? '提交中…' : '开始处理'}
            <span aria-hidden>→</span>
          </button>

          {history.length > 0 && (
            <div className="mt-8">
              <SectionTitle index="3" title="最近任务" />
              <ul className="space-y-2.5">
                {history.map((item) => (
                  <li key={item.run.id}>
                    <Link
                      to={`/batch/${item.run.id}`}
                      className="glass hover:border-line-strong flex items-center gap-4 rounded-[14px] px-4 py-3 transition-colors"
                    >
                      <span className="text-muted bg-soft grid size-10 shrink-0 place-items-center rounded-[10px]">
                        <svg viewBox="0 0 24 24" fill="none" className="size-5" aria-hidden>
                          <path
                            d="M3.5 7.5A2 2 0 0 1 5.5 5.5h4l2 2h7a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2v-10Z"
                            stroke="currentColor"
                            strokeWidth="1.6"
                            strokeLinejoin="round"
                          />
                        </svg>
                      </span>
                      <div className="min-w-0 flex-1">
                        <p className="text-ink text-[15px] font-medium">
                          {item.items.length} 张图片
                          <span className="text-success ml-2 text-[13px]">
                            {item.run.stage || item.run.status}
                          </span>
                        </p>
                        <p className="text-faint mt-0.5 text-[13px] tabular-nums">
                          {formatDateTime(item.created_at)}
                        </p>
                      </div>
                      <div className="hidden gap-1.5 sm:flex">
                        {item.items.slice(0, 5).map((entry) => (
                          <img
                            key={entry.source.id}
                            src={entry.source.url}
                            alt=""
                            className="border-line size-11 rounded-[7px] border object-cover"
                          />
                        ))}
                      </div>
                      <span className="text-faint" aria-hidden>
                        ›
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </section>
      </div>
    </div>
  )
}

function Watch({ runId }: { runId: string }) {
  const { data, live, isError } = useBatch(runId)
  const pack = useExportBatch()
  const cancel = useCancelRun(runId)
  const done = live.status && isTerminal(live.status)
  const canceled = live.status === 'canceled'
  const succeeded = data?.items.filter((item) => item.status === 'succeeded').length ?? 0
  const failed = data?.items.filter((item) => item.status === 'failed').length ?? 0
  const running = data?.items.filter((item) => item.status === 'running').length ?? 0
  const waiting = Math.max(0, (data?.items.length ?? 0) - succeeded - failed - running)

  if (!data && isError) {
    return (
      <div className="flex h-full flex-col items-center justify-center px-8 text-center">
        <h1 className="text-ink text-lg font-semibold">任务不存在</h1>
        <Link to="/batch" className="text-ink mt-4 text-sm">
          返回批量
        </Link>
      </div>
    )
  }

  const percent = done ? 100 : live.progress

  return (
    <div className="mx-auto max-w-[1240px] px-7 py-8 min-[1600px]:px-10 min-[1600px]:py-10">
      <header className="mb-6 flex flex-wrap items-end justify-between gap-4">
        <div className="min-w-0">
          <h1 className="text-ink text-[32px] leading-tight font-semibold tracking-tight min-[1600px]:text-[38px]">
            批量进度
          </h1>
          <p className="text-muted mt-2 text-sm" role="status" aria-live="polite">
            {canceled
              ? '任务已取消'
              : done
                ? failed
                  ? `已完成，${failed} 张失败`
                  : '全部完成'
                : live.stage || '处理中'}
            <span className="text-ink ml-2 tabular-nums">{percent}%</span>
          </p>
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <Link
            to="/batch"
            className="border-line text-muted hover:border-line-strong hover:text-ink flex items-center gap-2 rounded-[11px] border px-4 py-2.5 text-[13px] font-medium transition-colors"
          >
            <Glyph d="M12 5v14M5 12h14" className="size-4" />
            新任务
          </Link>
          {!done && (
            <button
              type="button"
              disabled={cancel.isPending}
              onClick={() => cancel.mutate()}
              className="border-line text-muted hover:border-danger hover:text-danger flex items-center gap-2 rounded-[11px] border px-4 py-2.5 text-[13px] font-medium transition-colors disabled:opacity-40"
            >
              <Glyph d="m6 6 12 12M18 6 6 18" className="size-4" />
              {cancel.isPending ? '取消中…' : '取消任务'}
            </button>
          )}
          <button
            type="button"
            disabled={!done || succeeded === 0 || pack.isPending}
            onClick={() => pack.mutate(runId)}
            className="bg-primary flex items-center gap-2 rounded-[11px] px-4 py-2.5 text-[13px] font-semibold text-[#0d0f11] transition-colors hover:bg-white disabled:opacity-40"
          >
            <Glyph d="M12 4v10m0 0 4-4m-4 4-4-4M5 19h14" className="size-4" />
            {pack.isPending ? '打包中…' : '打包下载'}
          </button>
        </div>
      </header>

      <div className="mb-5 h-2 overflow-hidden rounded-full bg-white/[0.07]">
        <div
          className="bg-primary h-full rounded-full transition-[width] duration-500"
          style={{ width: `${Math.max(percent, 2)}%` }}
        />
      </div>

      <div className="mb-6 grid grid-cols-2 gap-3 sm:grid-cols-4">
        <Stat
          icon={<Glyph d="M4 6h16M4 12h16M4 18h10" className="size-5" />}
          label="总任务"
          value={data?.items.length ?? 0}
          tone="text-ink"
        />
        <Stat
          icon={<Glyph d="M12 3a9 9 0 1 1-9 9" className="size-5" />}
          label="处理中"
          value={running}
          tone="text-ink"
        />
        <Stat
          icon={<Glyph d="m5 12.5 4.5 4.5L19 7" className="size-5" />}
          label="已完成"
          value={succeeded}
          tone="text-success"
        />
        <Stat
          icon={<Glyph d="M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18ZM12 8v4.5l3 1.8" className="size-5" />}
          label="等待中"
          value={waiting}
          tone="text-muted"
        />
      </div>

      {live.error && <p className="text-danger mb-3 text-sm">{live.error}</p>}

      <ul className="space-y-2.5">
        {(data?.items ?? []).map((item, index) => {
          const itemPercent =
            item.status === 'succeeded' ? 100 : item.status === 'running' ? percent : 0
          return (
            <li
              key={item.source.id}
              className="glass flex flex-wrap items-center gap-4 rounded-[16px] px-4 py-3.5"
            >
              <img
                src={item.source.url}
                alt=""
                className="bg-canvas size-[64px] shrink-0 rounded-[10px] object-cover"
              />
              <div className="min-w-[180px] flex-1">
                <div className="flex flex-wrap items-center gap-2">
                  <p className="text-ink text-[15px] font-semibold">
                    任务 {String(index + 1).padStart(2, '0')}
                  </p>
                  <StatusBadge status={item.status} />
                </div>
                <p className="text-faint mt-1 text-[13px] tabular-nums">
                  {item.source.width} × {item.source.height}
                  {item.outputs.length ? ` → ${item.outputs.length} 张结果` : ''}
                </p>
                {item.error && <p className="text-danger mt-0.5 text-[13px]">{item.error}</p>}
                {!isTerminal(item.status === 'pending' ? 'queued' : item.status) && (
                  <div className="mt-2 flex items-center gap-2">
                    <div className="h-1 max-w-[280px] flex-1 overflow-hidden rounded-full bg-white/10">
                      <div
                        className="bg-primary h-full rounded-full"
                        style={{ width: `${Math.max(itemPercent, 3)}%` }}
                      />
                    </div>
                    <span className="text-faint text-xs tabular-nums">{itemPercent}%</span>
                  </div>
                )}
              </div>

              <div className="flex items-center gap-1.5">
                {item.outputs.slice(0, 4).map((output) => (
                  <img
                    key={output.id}
                    src={output.url}
                    alt=""
                    className="border-line size-14 rounded-[8px] border object-cover"
                  />
                ))}
              </div>

              <span className="text-faint hidden text-[13px] tabular-nums sm:block">
                {formatDateTime(item.source.created_at)}
              </span>
            </li>
          )
        })}
      </ul>
    </div>
  )
}

function StatusBadge({ status }: { status: string }) {
  const map: Record<string, { label: string; className: string }> = {
    succeeded: { label: '已完成', className: 'text-success' },
    failed: { label: '失败', className: 'text-danger' },
    running: { label: '处理中', className: 'text-ink' },
    queued: { label: '等待中', className: 'text-muted' },
  }
  const state = map[status] ?? { label: '等待中', className: 'text-muted' }
  const icon =
    status === 'succeeded'
      ? 'm5 12.5 4.5 4.5L19 7'
      : status === 'failed'
        ? 'm6 6 12 12M18 6 6 18'
        : status === 'running'
          ? 'M12 3a9 9 0 1 1-9 9'
          : 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z'
  return (
    <span className={`flex items-center gap-1 text-[13px] ${state.className}`}>
      <Glyph d={icon} className="size-3.5" />
      {state.label}
    </span>
  )
}

function Stat({
  icon,
  label,
  value,
  tone,
}: {
  icon: React.ReactNode
  label: string
  value: number
  tone: string
}) {
  return (
    <div className="glass flex items-center gap-3 rounded-[14px] px-4 py-3">
      <span className={`${tone} shrink-0`} aria-hidden>
        {icon}
      </span>
      <div>
        <p className="text-faint text-[13px]">{label}</p>
        <p className={`text-xl font-semibold tabular-nums ${tone}`}>{value}</p>
      </div>
    </div>
  )
}

function Pipeline({
  draft,
  onChange,
  firstAsset,
}: {
  draft: BatchDraft
  onChange: (draft: BatchDraft) => void
  firstAsset?: Asset
}) {
  const toggle = (id: BatchTool) => {
    const selected = draft.selected.includes(id)
      ? draft.selected.filter((item) => item !== id)
      : [...draft.selected, id]
    onChange({ ...draft, selected })
  }

  const toggleDelivery = (ratio: '1:1' | '4:5' | '9:16') => {
    const delivery = draft.delivery.includes(ratio)
      ? draft.delivery.filter((item) => item !== ratio)
      : [...draft.delivery, ratio]
    onChange({ ...draft, delivery })
  }

  const on = (id: BatchTool) => draft.selected.includes(id)

  return (
    <div className="grid gap-3 sm:grid-cols-2">
      <StepCard
        title="去背景"
        hint="去掉背景，保留主体"
        on={on('remove_background')}
        onToggle={() => toggle('remove_background')}
      >
        <div className="flex items-stretch gap-3">
          <div
            className="relative h-[96px] flex-1 overflow-hidden rounded-[10px]"
            style={{
              backgroundImage:
                'linear-gradient(45deg,#202225 25%,transparent 25%,transparent 75%,#202225 75%),linear-gradient(45deg,#202225 25%,transparent 25%,transparent 75%,#202225 75%)',
              backgroundSize: '16px 16px',
              backgroundPosition: '0 0,8px 8px',
            }}
          >
            {firstAsset && (
              <img src={firstAsset.url} alt="" className="size-full object-cover opacity-95" />
            )}
          </div>
          <p className="text-faint flex w-[104px] shrink-0 items-end text-[13px] leading-relaxed">
            自动识别主体，边缘自然干净
          </p>
        </div>
      </StepCard>

      <StepCard
        title="换背景"
        hint="按描述替换背景"
        on={on('replace_background')}
        onToggle={() => toggle('replace_background')}
      >
        <input
          value={draft.prompt}
          onChange={(event) => onChange({ ...draft, prompt: event.target.value })}
          placeholder="例如：浅木色桌面，晨光"
          className="border-line text-ink placeholder:text-faint focus:border-line-strong w-full rounded-[9px] border bg-black/20 px-3 py-2 text-[13px] outline-none transition-colors"
        />
        <p className="text-faint mt-2 text-[13px]">或选择预设背景</p>
        <div className="mt-1.5 flex flex-wrap gap-1.5">
          {BG_PRESETS.map((preset) => (
            <button
              key={preset.label}
              type="button"
              onClick={() => onChange({ ...draft, prompt: preset.prompt })}
              className={`rounded-[8px] border px-2.5 py-1.5 text-xs transition-colors ${
                draft.prompt === preset.prompt
                  ? 'border-line-strong bg-soft text-ink'
                  : 'border-line text-muted hover:text-ink'
              }`}
            >
              {preset.label}
            </button>
          ))}
        </div>
      </StepCard>

      <StepCard
        title="调色"
        hint="亮度、对比度、饱和度"
        on={on('adjust_image')}
        onToggle={() => toggle('adjust_image')}
      >
        <div className="space-y-2">
          <Slider
            label="亮度"
            value={draft.brightness}
            onChange={(brightness) => onChange({ ...draft, brightness })}
          />
          <Slider
            label="对比度"
            value={draft.contrast}
            onChange={(contrast) => onChange({ ...draft, contrast })}
          />
          <Slider
            label="饱和度"
            value={draft.saturation}
            onChange={(saturation) => onChange({ ...draft, saturation })}
          />
        </div>
      </StepCard>

      <StepCard
        title="超分"
        hint="提高分辨率"
        on={on('upscale_image')}
        onToggle={() => toggle('upscale_image')}
      >
        <div className="flex gap-2">
          {([2, 4] as const).map((scale) => (
            <button
              key={scale}
              type="button"
              onClick={() => onChange({ ...draft, scale })}
              className={`flex-1 rounded-[9px] border px-3 py-2 text-[13px] font-medium transition-colors ${
                draft.scale === scale
                  ? 'border-line-strong bg-primary text-[#0d0f11]'
                  : 'border-line text-muted hover:text-ink'
              }`}
            >
              {scale} 倍
            </button>
          ))}
        </div>
        <p className="text-faint mt-2 text-[13px]">推荐 4 倍，兼顾画质与速度</p>
      </StepCard>

      <StepCard
        title="扩图"
        hint="扩展到指定比例"
        on={on('expand_canvas')}
        onToggle={() => toggle('expand_canvas')}
      >
        <div className="flex flex-wrap gap-1.5">
          {EXPAND_RATIOS.map((ratio) => (
            <button
              key={ratio}
              type="button"
              onClick={() => onChange({ ...draft, expandRatio: ratio })}
              className={`rounded-[8px] border px-3 py-1.5 text-[13px] transition-colors ${
                draft.expandRatio === ratio
                  ? 'border-line-strong bg-soft text-ink'
                  : 'border-line text-muted hover:text-ink'
              }`}
            >
              {ratio}
            </button>
          ))}
        </div>
        <p className="text-faint mt-2 text-[13px]">智能扩展，保持主体自然</p>
      </StepCard>

      <StepCard
        title="投放尺寸"
        hint="即将上线，第二阶段支持完整放入 1:1 / 4:5 / 9:16"
        on={false}
        onToggle={() => undefined}
        disabled
      >
        <div className="flex flex-wrap gap-1.5">
          {(['1:1', '4:5', '9:16'] as const).map((ratio) => (
            <button
              key={ratio}
              type="button"
              onClick={() => toggleDelivery(ratio)}
              className={`rounded-[8px] border px-3 py-1.5 text-[13px] transition-colors ${
                draft.delivery.includes(ratio)
                  ? 'border-line-strong bg-soft text-ink'
                  : 'border-line text-muted hover:text-ink'
              }`}
            >
              {ratio}
            </button>
          ))}
        </div>
        <p className="text-faint mt-2 text-[13px]">根据平台推荐尺寸，自动适配</p>
      </StepCard>
    </div>
  )
}

function StepCard({
  title,
  hint,
  on,
  onToggle,
  disabled = false,
  children,
}: {
  title: string
  hint: string
  on: boolean
  onToggle: () => void
  disabled?: boolean
  children?: React.ReactNode
}) {
  return (
    <div
      className={`rounded-[16px] border p-4 transition-colors ${
        on ? 'border-line-strong bg-white/[0.05]' : 'border-line bg-white/[0.02]'
      } ${disabled ? 'opacity-50' : ''}`}
    >
      <label
        className={`flex items-start gap-3 ${disabled ? 'cursor-not-allowed' : 'cursor-pointer'}`}
      >
        <span
          className={`mt-0.5 grid size-[18px] shrink-0 place-items-center rounded-full border-2 text-[10px] transition-colors ${
            on ? 'border-line-strong bg-primary text-[#0d0f11]' : 'border-line-strong text-transparent'
          }`}
          aria-hidden
        >
          ✓
        </span>
        <input
          type="checkbox"
          checked={on}
          onChange={onToggle}
          disabled={disabled}
          className="sr-only"
        />
        <span>
          <span className="text-ink block text-[15px] font-semibold">{title}</span>
          <span className="text-faint block text-[13px]">{hint}</span>
        </span>
      </label>
      {on && children && <div className="mt-3">{children}</div>}
    </div>
  )
}

function Slider({
  label,
  value,
  onChange,
}: {
  label: string
  value: number
  onChange: (value: number) => void
}) {
  return (
    <label className="flex items-center gap-3">
      <span className="text-faint w-12 shrink-0 text-[13px]">{label}</span>
      <input
        type="range"
        min={-1}
        max={1}
        step={0.05}
        value={value}
        onChange={(event) => onChange(Number(event.target.value))}
        className="flex-1"
      />
      <span className="text-muted w-9 shrink-0 text-right text-[13px] tabular-nums">
        {value > 0 ? '+' : ''}
        {Math.round(value * 100)}
      </span>
    </label>
  )
}

function FormatChip({
  active,
  label,
  onClick,
}: {
  active: boolean
  label: string
  onClick: () => void
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={`flex items-center gap-1.5 rounded-full px-2 py-1 text-[13px] transition-colors ${
        active ? 'text-ink' : 'text-faint hover:text-muted'
      }`}
    >
      <span
        aria-hidden
        className={`grid size-4 place-items-center rounded-full border-2 ${
          active ? 'border-line-strong bg-primary text-[#0d0f11]' : 'border-line-strong text-transparent'
        }`}
      >
        <span className="size-1 rounded-full bg-current" />
      </span>
      {label}
    </button>
  )
}

/** 统一用线性 SVG 表达状态与动作，避免混用 ▤ ◌ ✓ 这类字形。 */
function Glyph({ d, className = 'size-4' }: { d: string; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden>
      <path
        d={d}
        stroke="currentColor"
        strokeWidth="1.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}

function SectionTitle({ index, title }: { index: string; title: string }) {
  return (
    <div className="mb-3 flex items-center gap-2">
      <span className="text-muted bg-soft grid size-6 place-items-center rounded-[7px] text-[13px] font-semibold">
        {index}
      </span>
      <h2 className="text-ink text-[17px] font-semibold">{title}</h2>
    </div>
  )
}
