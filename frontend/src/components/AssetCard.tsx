import type { Asset } from '@/api/assets'
import { formatBytes, formatDateTime } from '@/lib/format'

export default function AssetCard({ asset, onSelect }: { asset: Asset; onSelect?: () => void }) {
  return (
    <button
      type="button"
      onClick={onSelect}
      title="点击打开编辑"
      className="border-line bg-canvas/60 hover:border-line-strong group overflow-hidden rounded-[14px] border text-left transition-colors"
    >
      <div className="relative aspect-square">
        <img
          src={asset.url}
          alt=""
          loading="lazy"
          className="size-full object-contain transition-transform duration-200 group-hover:scale-[1.02]"
        />
        {asset.has_alpha && (
          <span className="text-ink absolute top-2 left-2 rounded bg-black/60 px-1.5 py-0.5 text-[13px] backdrop-blur">
            透明底
          </span>
        )}
      </div>

      <dl className="text-muted space-y-0.5 px-3 py-2.5 text-[13px]">
        <div className="text-ink font-medium">
          {asset.width} × {asset.height}
        </div>
        <div>
          {asset.image_format} · {formatBytes(asset.size_bytes)}
        </div>
        <div className="text-faint">{formatDateTime(asset.created_at)}</div>
      </dl>
    </button>
  )
}
