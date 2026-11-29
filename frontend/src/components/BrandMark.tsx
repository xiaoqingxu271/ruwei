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
        <svg viewBox="0 0 32 32" fill="none" className="size-[64%]">
          <g stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
            <path d="M7 13V11a4 4 0 0 1 4-4h2" />
            <path d="M19 7h2a4 4 0 0 1 4 4v2" />
            <path d="M25 19v2a4 4 0 0 1-4 4h-2" />
            <path d="M13 25h-2a4 4 0 0 1-4-4v-2" />
          </g>
          <circle cx="16" cy="16" r="2.6" fill="currentColor" />
        </svg>
      </span>
      {children}
    </span>
  )
}
