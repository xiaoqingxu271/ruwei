import type { ReactNode } from 'react'

import { buttonClass, type ButtonLook } from '@/components/ui/buttonStyles'

/**
 * 全站统一的按压反馈。传 progress 时按钮自身变成进度指示，
 * 这样「正在跑的是我点的那个」不必再靠整排变淡来表达。
 */
export default function Button({
  children,
  onClick,
  title,
  disabled,
  active,
  variant = 'ghost',
  size = 'md',
  block,
  progress = null,
  className,
  'aria-haspopup': ariaHasPopup,
  'aria-expanded': ariaExpanded,
}: ButtonLook & {
  children: ReactNode
  onClick: () => void
  title?: string
  disabled?: boolean
  progress?: number | null
  className?: string
  'aria-haspopup'?: 'menu' | 'dialog' | 'listbox' | 'tree' | 'grid' | boolean
  'aria-expanded'?: boolean
}) {
  const running = progress !== null
  const filled = Math.max(0, Math.min(100, progress ?? 0))

  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      title={title}
      aria-label={variant === 'icon' && title ? title : undefined}
      aria-pressed={active}
      aria-haspopup={ariaHasPopup}
      aria-expanded={ariaExpanded}
      aria-busy={running || undefined}
      className={[buttonClass({ variant, size, active: active || running, block }), className]
        .filter(Boolean)
        .join(' ')}
    >
      {running && variant !== 'icon' ? (
        <span className="flex items-center justify-center gap-1.5">
          {children}
          <span className="tabular-nums opacity-70">{Math.round(filled)}%</span>
        </span>
      ) : (
        children
      )}
      {running && (
        <span
          className={`absolute bottom-0 left-0 h-[2px] ${
            variant === 'solid' ? 'bg-black/30' : 'bg-brand-strong/60'
          }`}
          style={{ width: `${Math.max(filled, 4)}%` }}
        />
      )}
    </button>
  )
}
