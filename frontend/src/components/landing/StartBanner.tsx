import { ArrowUpRight } from 'lucide-react'
import { Link } from 'react-router-dom'

export default function StartBanner({ label, to }: { label: string; to: string }) {
  return (
    <section id="start" className="scroll-mt-24 px-5 pb-20 sm:px-8 lg:pb-28">
      <div className="relative mx-auto max-w-[1440px] overflow-hidden rounded-[24px] border border-white/10 bg-paper">
        <img
          src="/showcase/skincare.webp"
          alt="清透水感护肤品 AI 演示场景"
          width={1200}
          height={900}
          loading="lazy"
          className="absolute inset-0 size-full object-cover object-center"
        />
        <div className="absolute inset-0 bg-[linear-gradient(90deg,rgb(10_12_10/0.96)_0%,rgb(10_12_10/0.82)_42%,rgb(10_12_10/0.18)_100%)]" />
        <div className="relative flex min-h-[420px] items-center px-7 py-14 sm:px-12 lg:px-16">
          <div className="max-w-xl">
            <h2 className="text-[34px] leading-tight font-semibold tracking-[-0.035em] text-white text-balance sm:text-[48px]">
              下一张商品大片，从这句话开始
            </h2>
            <p className="mt-4 max-w-md text-[15px] leading-relaxed text-white/75">
              第一句需求就能拿到候选图，再继续精修到你满意。
            </p>
            <Link
              to={to}
              className="bg-primary mt-8 inline-flex items-center gap-2 rounded-[12px] px-6 py-3 text-[15px] font-semibold whitespace-nowrap text-[#15180f] transition-all duration-150 hover:bg-[#e8ffa5] active:scale-[0.98]"
            >
              {label}
              <ArrowUpRight className="size-4" strokeWidth={1.9} />
            </Link>
          </div>
        </div>
      </div>
    </section>
  )
}
