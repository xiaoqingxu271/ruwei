import type { ReactNode } from 'react'

/** 工作台页头：原型里每个页面都是大标题 + 一行说明 + 右侧操作。 */
export default function PageHeader({
  title,
  subtitle,
  actions,
}: {
  title: ReactNode
  subtitle?: ReactNode
  actions?: ReactNode
}) {
  return (
    <header className="mb-8 flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
      <div className="min-w-0">
        <h1 className="text-ink text-[32px] leading-[1.15] font-semibold tracking-tight text-balance min-[1600px]:text-[38px]">
          {title}
        </h1>
        {subtitle && (
          <p className="text-muted mt-2 max-w-2xl text-sm leading-relaxed">{subtitle}</p>
        )}
      </div>
      {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
    </header>
  )
}
