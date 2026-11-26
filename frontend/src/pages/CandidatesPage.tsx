import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'

import type { Asset } from '@/api/assets'
import ProgressBar from '@/components/ui/ProgressBar'
import { useRun } from '@/hooks/useRun'
import { useCreateSession } from '@/hooks/useSessions'
import { shortTitle } from '@/lib/format'

export default function CandidatesPage() {
  const { runId = '' } = useParams()
  const navigate = useNavigate()
  const [picked, setPicked] = useState<string | null>(null)
  const { status, progress, stage, error, prompt, candidates, notFound } = useRun(runId || null)
  const createSession = useCreateSession()

  // 采用一张进入编辑，同批其余候选一并带进会话图片墙
  const adopt = () =>
    picked &&
    createSession.mutate(
      {
        current_asset_id: picked,
        asset_ids: candidates.map((asset) => asset.id),
        title: prompt ?? undefined,
      },
      { onSuccess: (session) => navigate(`/editor/${session.id}`) },
    )

  if (notFound) {
    return <Centered title="任务不存在" hint="链接可能已失效，回到创作页重新开始。" />
  }

  if (status === 'failed' || status === 'canceled') {
    return (
      <Centered title="生成失败" hint={error ?? '未知原因'}>
        <Link
          to="/create"
          className="bg-primary glow-primary mt-5 rounded-[11px] px-5 py-2.5 text-sm font-semibold text-white"
        >
          返回重试
        </Link>
      </Centered>
    )
  }

  if (status !== 'succeeded') {
    return <Progress percent={progress} stage={stage} />
  }

  return (
    <div className="mx-auto max-w-[1240px] px-7 py-8 min-[1600px]:px-10 min-[1600px]:py-10">
      <header className="mb-6 flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-ink text-[32px] leading-tight font-semibold tracking-tight min-[1600px]:text-[38px]">
            选出一张
          </h1>
          <p className="text-muted mt-2 max-w-2xl text-sm">
            挑一张满意的进入编辑，其余候选图会留在会话图片墙随时切回。
          </p>
        </div>
        <button
          type="button"
          disabled={!picked || createSession.isPending}
          onClick={adopt}
          className="bg-primary glow-primary flex shrink-0 items-center gap-2 rounded-[11px] px-6 py-3 text-sm font-semibold text-white transition-all duration-150 hover:brightness-110 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-40 disabled:active:scale-100"
        >
          {createSession.isPending ? '打开中…' : picked ? '进入编辑' : '先点选一张'}
          <span aria-hidden>→</span>
        </button>
      </header>

      <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
        {candidates.map((asset, index) => (
          <Candidate
            key={asset.id}
            asset={asset}
            index={index}
            title={prompt ? shortTitle(prompt, 14) : '候选图'}
            selected={picked === asset.id}
            onSelect={() => setPicked(asset.id)}
          />
        ))}
      </div>

      <footer className="text-faint mt-6 flex items-center justify-between gap-4 text-[13px]">
        <Link to="/create" className="hover:text-ink flex items-center gap-2 transition-colors">
          <span aria-hidden>▦</span> 回到创作页
        </Link>
        <span className="tabular-nums">{candidates.length} 张候选图</span>
      </footer>
    </div>
  )
}

function Candidate({
  asset,
  index,
  title,
  selected,
  onSelect,
}: {
  asset: Asset
  index: number
  title: string
  selected: boolean
  onSelect: () => void
}) {
  return (
    <button
      type="button"
      onClick={onSelect}
      aria-pressed={selected}
      className={`group relative block overflow-hidden rounded-[18px] border-2 bg-[#0b101d] text-left transition-all duration-200 ${
        selected
          ? 'border-brand shadow-[0_24px_60px_-24px_rgb(91_124_250/0.75)]'
          : 'border-white/10 hover:-translate-y-0.5 hover:border-white/25'
      }`}
    >
      <img
        src={asset.url}
        alt={`候选图 ${index + 1}`}
        loading="lazy"
        className="block max-h-[52vh] w-full object-contain transition-transform duration-300 group-hover:scale-[1.01]"
      />

      <span
        className={`absolute top-3 left-3 grid size-8 place-items-center rounded-[9px] text-[13px] font-semibold tabular-nums backdrop-blur ${
          selected ? 'bg-brand text-white' : 'bg-black/55 text-white/85'
        }`}
      >
        {index + 1}
      </span>

      {selected && (
        <span className="bg-primary absolute top-3 right-3 flex items-center gap-1.5 rounded-full px-3 py-1 text-[13px] font-medium text-white">
          ✓ 已选
        </span>
      )}

      <span className="absolute inset-x-0 bottom-0 bg-linear-to-t from-black/85 via-black/45 to-transparent px-4 pt-10 pb-3.5">
        <span className="text-ink block truncate text-[17px] font-semibold">{title}</span>
        <span className="text-muted mt-0.5 flex items-center gap-1 text-[13px] tabular-nums">
          {asset.width} × {asset.height} · {asset.image_format} ›
        </span>
      </span>
    </button>
  )
}

function Progress({ percent, stage }: { percent: number; stage: string }) {
  return (
    <Centered title="正在生成" hint={stage || '任务已提交，正在排队'}>
      <ProgressBar value={percent} className="mt-6 h-1 w-64 rounded-full" />
      <p className="text-faint mt-2 text-xs tabular-nums">{percent}%</p>
    </Centered>
  )
}

function Centered({
  title,
  hint,
  children,
}: {
  title: string
  hint: string
  children?: React.ReactNode
}) {
  return (
    <div className="flex h-full flex-col items-center justify-center px-8 text-center">
      <h1 className="text-ink text-xl font-semibold">{title}</h1>
      <p className="text-muted mt-1 max-w-md text-sm">{hint}</p>
      {children}
    </div>
  )
}
