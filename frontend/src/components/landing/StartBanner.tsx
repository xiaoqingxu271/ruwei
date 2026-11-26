import { Link } from 'react-router-dom'

export default function StartBanner({ label, to }: { label: string; to: string }) {
  return (
    <section id="start" className="mx-auto max-w-[1400px] px-7 pb-16 min-[1600px]:px-10">
      <div className="glass relative isolate overflow-hidden rounded-[24px] px-8 py-16 text-center">
        <div className="relative">
          <h2 className="text-ink text-[28px] font-semibold tracking-tight text-balance sm:text-[38px]">
            把商品图交给智能体
          </h2>
          <p className="text-muted mx-auto mt-3 max-w-md text-[15px] leading-relaxed">
            登录即可开始，第一句需求就能拿到可上架的候选图。
          </p>

          <Link
            to={to}
            className="bg-primary mt-8 inline-flex items-center gap-2 rounded-[12px] px-7 py-3 text-[15px] font-semibold text-[#0d0f11] transition-colors duration-150 hover:bg-white active:scale-[0.98]"
          >
            {label}
            <span aria-hidden>→</span>
          </Link>
        </div>
      </div>
    </section>
  )
}
