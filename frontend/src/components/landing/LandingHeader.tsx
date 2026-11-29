import { ArrowUpRight } from 'lucide-react'
import { Link } from 'react-router-dom'

import BrandMark from '@/components/BrandMark'

const NAV = [
  { label: '案例', href: '#cases' },
  { label: '产品功能', href: '#features' },
  { label: '交付流程', href: '#steps' },
]

export default function LandingHeader({ account }: { account: string | null }) {
  return (
    <header className="absolute inset-x-0 top-0 z-40 border-b border-white/12">
      <div className="mx-auto flex h-[80px] max-w-[1440px] items-center gap-9 px-5 sm:px-8 lg:px-12">
        <Link to="/" aria-label="入微首页" className="shrink-0">
          <BrandMark size="md">
            <span className="flex flex-col leading-none">
              <span className="text-[16px] font-semibold tracking-[0.04em] text-white">入微</span>
              <span className="mt-1 text-[9px] font-medium tracking-[0.24em] text-white/45">RUWEI</span>
            </span>
          </BrandMark>
        </Link>

        <nav className="hidden items-center gap-7 text-sm text-white/65 lg:flex" aria-label="站点导航">
          {NAV.map((item) => (
            <a key={item.href} href={item.href} className="transition-colors hover:text-white">
              {item.label}
            </a>
          ))}
        </nav>

        <div className="ml-auto flex items-center gap-4">
          {account ? (
            <Link to="/create" className="hidden text-sm text-white/65 transition-colors hover:text-white sm:block">
              {account}
            </Link>
          ) : (
            <Link to="/auth" className="hidden text-sm text-white/65 transition-colors hover:text-white sm:block">
              登录
            </Link>
          )}
          <Link
            to={account ? '/create' : '/auth'}
            className="bg-primary flex shrink-0 items-center gap-1.5 rounded-full px-4 py-2.5 text-sm font-semibold whitespace-nowrap text-[#15180f] transition-all duration-150 hover:bg-[#e8ffa5] active:scale-[0.98]"
          >
            {account ? '进入工作台' : '免费开始'}
            <ArrowUpRight className="size-4" strokeWidth={1.9} />
          </Link>
        </div>
      </div>
    </header>
  )
}
