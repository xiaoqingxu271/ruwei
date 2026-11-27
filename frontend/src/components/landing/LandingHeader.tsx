import { Link } from 'react-router-dom'

import BrandMark from '@/components/BrandMark'

const NAV = [
  { label: '产品功能', href: '#features' },
  { label: '交付流程', href: '#steps' },
  { label: '开始创作', href: '#start' },
]

export default function LandingHeader({ account }: { account: string | null }) {
  return (
    <header className="absolute inset-x-0 top-0 z-20">
      <div className="mx-auto flex max-w-[1400px] items-center gap-10 px-7 py-5 min-[1600px]:px-10">
        <Link to="/" aria-label="AI 修图智能体首页" className="shrink-0">
          <BrandMark size="md">
            <span className="text-ink text-[17px] font-semibold tracking-wide">
              AI 修图智能体
            </span>
          </BrandMark>
        </Link>

        <nav className="text-muted hidden items-center gap-8 text-sm lg:flex" aria-label="站点导航">
          {NAV.map((item) => (
            <a key={item.label} href={item.href} className="hover:text-ink transition-colors">
              {item.label}
            </a>
          ))}
        </nav>

        <div className="ml-auto flex items-center gap-5">
          {account ? (
            <Link
              to="/create"
              className="text-muted hover:text-ink hidden text-sm transition-colors sm:block"
            >
              {account}
            </Link>
          ) : (
            <Link to="/auth" className="text-muted hover:text-ink hidden text-sm transition-colors sm:block">
              登录
            </Link>
          )}
          <Link
            to={account ? '/create' : '/auth'}
            className="bg-primary flex shrink-0 items-center gap-2 rounded-[11px] px-4 py-2.5 text-sm font-semibold whitespace-nowrap text-[#0d0f11] transition-colors duration-150 hover:bg-white active:scale-[0.98] sm:px-5"
          >
            {account ? '进入工作台' : '免费开始'}
            <span aria-hidden>→</span>
          </Link>
        </div>
      </div>
    </header>
  )
}
