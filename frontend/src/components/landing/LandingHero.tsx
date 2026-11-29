import { ArrowDown, ArrowUpRight } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'

import { SHOWCASE_CASES } from '@/lib/showcase'

export default function LandingHero({ entry }: { entry: { label: string; to: string } }) {
  const [activeId, setActiveId] = useState('watch')
  const comparisons = SHOWCASE_CASES.filter((item) => item.original)
  const active = comparisons.find((item) => item.id === activeId) ?? comparisons[0]

  return (
    <section className="relative isolate min-h-[100dvh] overflow-hidden bg-[#111310]">
      <img
        key={active.id}
        src={active.image}
        alt={`${active.title} AI 演示场景`}
        width={1200}
        height={900}
        loading="eager"
        fetchPriority="high"
        className="animate-fade-in absolute inset-0 -z-20 size-full object-cover object-center"
      />
      <div className="absolute inset-0 -z-10 bg-[linear-gradient(90deg,rgb(7_9_7/0.82)_0%,rgb(7_9_7/0.38)_58%,rgb(7_9_7/0.16)_100%)]" />
      <div className="absolute inset-0 -z-10 bg-[linear-gradient(180deg,rgb(7_9_7/0.36)_0%,transparent_35%,rgb(7_9_7/0.72)_100%)]" />

      <div className="mx-auto flex min-h-[100dvh] max-w-[1440px] items-center px-5 pt-28 pb-10 sm:px-8 lg:px-12 lg:pt-32 lg:pb-24">
        <div className="w-full">
          <div className="max-w-[880px]">
            <h1 className="text-[48px] leading-[1.06] font-semibold tracking-[-0.055em] text-white text-balance sm:text-[68px] lg:text-[82px] xl:text-[92px]">
              <span className="block">让每一件商品，</span>
              <span className="mt-1 block">都有自己的大片。</span>
            </h1>
            <p className="mt-6 max-w-[480px] text-[15px] leading-relaxed text-white/70 sm:text-[17px]">
              AI 商品图创作与精修，从场景生成、局部编辑到多尺寸交付。
            </p>

            <div className="mt-8 flex flex-wrap items-center gap-5">
              <Link
                to={entry.to}
                className="bg-primary inline-flex items-center gap-2 rounded-full px-6 py-3 text-[15px] font-semibold whitespace-nowrap text-[#15180f] transition-all duration-150 hover:bg-[#e8ffa5] active:scale-[0.98]"
              >
                {entry.label}
                <ArrowUpRight className="size-4" strokeWidth={1.9} />
              </Link>
              <a
                href="#cases"
                className="inline-flex items-center gap-2 border-b border-white/30 py-2 text-[14px] font-medium text-white/80 transition-colors hover:border-white hover:text-white"
              >
                查看案例
                <ArrowDown className="size-4" strokeWidth={1.7} />
              </a>
            </div>
          </div>

          <div className="mt-12 flex gap-3 lg:absolute lg:right-12 lg:bottom-12 lg:mt-0 lg:w-[280px] lg:flex-col lg:gap-2" aria-label="切换首屏案例">
            {comparisons.map((item, index) => (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveId(item.id)}
                aria-pressed={item.id === active.id}
                className={`group flex min-w-0 items-center gap-2.5 text-left transition-all lg:gap-4 lg:border-t lg:py-3 ${
                  item.id === active.id
                    ? 'text-white lg:border-white/70'
                    : 'text-white/55 hover:text-white lg:border-white/20'
                }`}
              >
                <span className="hidden w-5 shrink-0 text-[11px] tabular-nums lg:block">
                  {String(index + 1).padStart(2, '0')}
                </span>
                <span className={`block w-[82px] shrink-0 overflow-hidden rounded-[9px] border transition-colors sm:w-[96px] lg:w-[64px] ${
                  item.id === active.id ? 'border-brand' : 'border-white/20 group-hover:border-white/50'
                }`}>
                  <img
                    src={item.image}
                    alt=""
                    width={1200}
                    height={900}
                    className="aspect-[16/10] w-full object-cover lg:aspect-square"
                  />
                </span>
                <span className="hidden min-w-0 lg:block">
                  <span className="block truncate text-[13px] font-medium">{item.title}</span>
                  <span className="mt-0.5 block text-[11px] text-white/45">{item.category}</span>
                </span>
              </button>
            ))}
          </div>
        </div>
      </div>
    </section>
  )
}
