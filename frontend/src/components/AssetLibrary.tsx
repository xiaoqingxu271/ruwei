import { useState } from 'react'

import type { LibraryGroup } from '@/api/assets'
import AssetCard from '@/components/AssetCard'
import { formatDateTime } from '@/lib/format'
import { KIND_LABELS } from '@/lib/marketing'

export default function AssetLibrary({
  groups,
  onOpenSession,
  onOpenAsset,
}: {
  groups: LibraryGroup[]
  onOpenSession: (sessionId: string) => void
  onOpenAsset: (assetId: string) => void
}) {
  return (
    <ul className="grid gap-4 md:grid-cols-2 min-[1500px]:grid-cols-3">
      {groups.map((group) => (
        <LibraryGroupCard
          key={group.session_id ?? 'orphan'}
          group={group}
          onOpenSession={onOpenSession}
          onOpenAsset={onOpenAsset}
        />
      ))}
    </ul>
  )
}

function LibraryGroupCard({
  group,
  onOpenSession,
  onOpenAsset,
}: {
  group: LibraryGroup
  onOpenSession: (sessionId: string) => void
  onOpenAsset: (assetId: string) => void
}) {
  const [open, setOpen] = useState(false)
  const openGroup = () => {
    if (group.session_id) onOpenSession(group.session_id)
    else onOpenAsset(group.cover.id)
  }

  return (
    <li className="glass overflow-hidden rounded-[18px] transition-colors hover:border-white/15">
      <div className="flex items-stretch gap-3.5 p-3">
        <button
          type="button"
          onClick={openGroup}
          className="bg-canvas group relative size-[104px] shrink-0 overflow-hidden rounded-[12px]"
          aria-label={`打开 ${group.title}`}
        >
          <img src={group.cover.url} alt="" className="size-full object-cover" />
          <span
            aria-hidden
            className="absolute inset-0 grid place-items-center bg-black/20 opacity-0 transition-opacity group-hover:opacity-100"
          >
            <span className="grid size-8 place-items-center rounded-full bg-white/85 text-black">▶</span>
          </span>
        </button>

        <div className="flex min-w-0 flex-1 flex-col">
          <div className="flex items-start justify-between gap-2">
            <button type="button" onClick={openGroup} className="min-w-0 text-left">
              <span className="text-ink block truncate text-[15px] font-medium">
                {group.title}
              </span>
            </button>
            <span className="text-faint shrink-0 text-lg leading-none tracking-widest">⋯</span>
          </div>

          <span className="text-faint mt-1 flex items-center gap-1.5 text-[13px] tabular-nums">
            <svg viewBox="0 0 24 24" fill="none" className="size-3.5" aria-hidden>
              <rect x="3.5" y="5" width="17" height="14" rx="3" stroke="currentColor" strokeWidth="1.8" />
              <path d="M3.8 15.5 8 11.4a2 2 0 0 1 2.7 0l4 3.9" stroke="currentColor" strokeWidth="1.8" />
            </svg>
            {group.assets.length} 张 · {formatDateTime(group.updated_at)}
          </span>

          <p className="text-faint mt-2 line-clamp-2 flex-1 text-[13px] leading-relaxed">
            {[...new Set(group.assets.map((asset) => KIND_LABELS[asset.kind]))].join(' · ')}
            {' · '}可继续编辑或导出物料
          </p>

          <div className="mt-2 flex justify-end">
            <button
              type="button"
              onClick={() =>
                group.assets.length > 1 ? setOpen((value) => !value) : openGroup()
              }
              aria-expanded={group.assets.length > 1 ? open : undefined}
              className="border-line text-muted hover:border-line-strong hover:text-ink rounded-[9px] border px-3 py-1.5 text-[13px] font-medium transition-colors"
            >
              {group.assets.length > 1 ? (open ? '收起' : '展开') : '打开'} ›
            </button>
          </div>
        </div>
      </div>

      {open && (
        <div className="border-line grid grid-cols-2 gap-3 border-t p-3 sm:grid-cols-3">
          {group.assets.map((asset) => (
            <AssetCard
              key={asset.id}
              asset={asset}
              onSelect={() =>
                group.session_id ? onOpenSession(group.session_id) : onOpenAsset(asset.id)
              }
            />
          ))}
        </div>
      )}
    </li>
  )
}
