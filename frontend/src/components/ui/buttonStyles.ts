export type ButtonVariant = 'ghost' | 'solid' | 'outline' | 'icon'
export type ButtonSize = 'sm' | 'md'

const BASE =
  'relative overflow-hidden font-medium whitespace-nowrap transition-all duration-150 active:scale-[0.97] disabled:cursor-not-allowed disabled:opacity-40 disabled:active:scale-100'

const SHAPE: Record<ButtonSize, string> = {
  sm: 'rounded-chip px-2.5 py-1 text-[13px] leading-5',
  md: 'rounded-control px-3 py-1.5 text-[13px] leading-5',
}

const ICON_SHAPE: Record<ButtonSize, string> = {
  sm: 'rounded-chip grid size-7 place-items-center text-sm',
  md: 'rounded-chip grid size-8 place-items-center text-sm',
}

const IDLE: Record<ButtonVariant, string> = {
  ghost: 'text-muted hover:bg-soft hover:text-ink',
  solid: 'bg-primary text-white glow-primary hover:brightness-110',
  outline: 'border-line text-muted hover:border-line-strong hover:bg-soft hover:text-ink border',
  icon: 'text-muted hover:bg-soft hover:text-ink',
}

const ON: Record<ButtonVariant, string> = {
  ghost: 'bg-brand-soft text-brand-strong',
  solid: 'bg-primary text-white glow-primary',
  outline: 'border-brand/60 bg-brand-soft text-brand-strong border',
  icon: 'bg-brand-soft text-brand-strong',
}

export type ButtonLook = {
  variant?: ButtonVariant
  size?: ButtonSize
  active?: boolean
  block?: boolean
}

/** 供 Link 等非 button 元素复用同一套手感。 */
export function buttonClass({ variant = 'ghost', size = 'md', active, block }: ButtonLook = {}) {
  return [
    BASE,
    variant === 'icon' ? ICON_SHAPE[size] : SHAPE[size],
    active ? ON[variant] : IDLE[variant],
    block ? 'w-full' : '',
  ]
    .filter(Boolean)
    .join(' ')
}
