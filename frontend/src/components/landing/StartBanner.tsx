import { Link } from 'react-router-dom'

export default function StartBanner({ label, to }: { label: string; to: string }) {
  return (
    <section id="start" className="mx-auto max-w-[1400px] px-7 pb-16 min-[1600px]:px-10">
      <div className="glass relative isolate overflow-hidden rounded-[24px] px-8 py-16 text-center">
        <div
          aria-hidden
          className="pointer-events-none absolute inset-x-0 -top-40 h-80 bg-[radial-gradient(50%_60%_at_50%_0%,rgb(91_124_250/0.35),transparent_75%)]"
        />
        <div aria-hidden className="bg-grid absolute inset-0 opacity-50" />

        <div className="relative">
          <h2 className="text-ink text-[28px] font-semibold tracking-tight text-balance sm:text-[38px]">
            把商品图交给智能体
          </h2>
          <p className="text-muted mx-auto mt-3 max-w-md text-[15px] leading-relaxed">
            登录即可开始，第一句需求就能拿到可上架的候选图。
          </p>

          <Link
            to={to}
            className="bg-primary glow-primary mt-8 inline-flex items-center gap-2 rounded-[12px] px-7 py-3 text-[15px] font-semibold text-white transition-all duration-150 hover:brightness-110 active:scale-[0.98]"
          >
            {label}
            <span aria-hidden>→</span>
          </Link>
        </div>
      </div>
    </section>
  )
}
