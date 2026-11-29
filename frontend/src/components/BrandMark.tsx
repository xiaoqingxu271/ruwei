import type { ReactNode } from 'react'

const GLYPH_SIZE = {
  sm: 'size-7 rounded-[8px]',
  md: 'size-9 rounded-[10px]',
  lg: 'size-14 rounded-[16px]',
} as const

export default function BrandMark({
  size = 'md',
  className = '',
  children,
}: {
  size?: 'sm' | 'md' | 'lg'
  className?: string
  children?: ReactNode
}) {
  return (
    <span className={`inline-flex items-center gap-2.5 ${className}`}>
      <span
        className={`bg-primary grid shrink-0 place-items-center text-[#15180f] shadow-[0_8px_24px_-12px_rgb(207_242_117/0.45)] ${GLYPH_SIZE[size]}`}
        aria-hidden
      >
        <svg viewBox="0 0 24 24" fill="none" className="size-[58%]">
          <rect x="3.5" y="3.5" width="12" height="12" rx="3.5" stroke="currentColor" strokeWidth="2" />
          <path
            d="M8.5 20.5H17a3.5 3.5 0 0 0 3.5-3.5V8.5"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
          />
          <circle cx="15.5" cy="3.5" r="1.55" fill="currentColor" />
        </svg>
      </span>
      {children}
    </span>
  )
}
