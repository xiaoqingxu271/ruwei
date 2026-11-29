import { ChevronsLeftRight } from 'lucide-react'
import { useState } from 'react'

type BeforeAfterProps = {
  original: string
  result: string
  title: string
  eager?: boolean
  compact?: boolean
}

export default function BeforeAfter({
  original,
  result,
  title,
  eager = false,
  compact = false,
}: BeforeAfterProps) {
  const [position, setPosition] = useState(52)

  return (
    <figure className="min-w-0">
      <div
        className={`group relative w-full overflow-hidden border border-white/12 bg-[#20221f] shadow-[0_32px_90px_-32px_rgb(0_0_0/0.8)] focus-within:ring-2 focus-within:ring-brand focus-within:ring-offset-2 focus-within:ring-offset-canvas ${
          compact ? 'rounded-[16px]' : 'rounded-[20px]'
        }`}
      >
        <div className="relative aspect-[4/3] w-full">
          <img
            src={result}
            alt={`${title}精修后，AI 演示场景图`}
            width={1200}
            height={900}
            loading={eager ? 'eager' : 'lazy'}
            fetchPriority={eager ? 'high' : 'auto'}
            className="absolute inset-0 size-full object-cover"
          />
          <img
            src={original}
            alt={`${title}精修前，AI 演示原图`}
            width={1200}
            height={900}
            loading={eager ? 'eager' : 'lazy'}
            fetchPriority={eager ? 'high' : 'auto'}
            className="absolute inset-0 size-full object-cover"
            style={{ clipPath: `inset(0 ${100 - position}% 0 0)` }}
          />

          <div
            aria-hidden
            className="pointer-events-none absolute inset-y-0 w-px bg-white/90 shadow-[0_0_16px_rgb(0_0_0/0.45)]"
            style={{ left: `${position}%` }}
          >
            <span className="absolute top-1/2 left-1/2 grid size-10 -translate-x-1/2 -translate-y-1/2 place-items-center rounded-full border border-white/70 bg-[#111310]/85 text-white shadow-[0_8px_24px_rgb(0_0_0/0.35)] backdrop-blur-md">
              <ChevronsLeftRight className="size-5" strokeWidth={1.8} />
            </span>
          </div>

          <input
            type="range"
            min={0}
            max={100}
            step={1}
            value={position}
            onChange={(event) => setPosition(Number(event.target.value))}
            aria-label={`拖动对比${title}精修前后`}
            className="absolute inset-0 z-10 size-full cursor-ew-resize opacity-0"
          />
        </div>
      </div>
      <figcaption className="text-muted mt-3 flex items-center justify-between gap-3 text-[13px]">
        <span>精修前</span>
        <span className="text-faint">拖动对比</span>
        <span>精修后</span>
      </figcaption>
    </figure>
  )
}
