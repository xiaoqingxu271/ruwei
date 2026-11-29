import { ArrowUpRight } from 'lucide-react'

import { SHOWCASE_CASES } from '@/lib/showcase'

const CARD_LAYOUT = [
  'xl:col-span-7',
  'xl:col-span-5',
  'xl:col-span-3',
  'xl:col-span-3',
  'xl:col-span-3',
  'xl:col-span-3',
]

type CaseGalleryProps = {
  onUse: (prompt: string) => void
}

export default function CaseGallery({ onUse }: CaseGalleryProps) {
  return (
    <section id="cases" className="mx-auto max-w-[1440px] scroll-mt-24 px-5 py-20 sm:px-8 lg:py-28">
      <div className="max-w-2xl">
        <h2 className="text-ink text-[32px] leading-tight font-semibold tracking-[-0.03em] text-balance sm:text-[44px]">
          一张原图，长出一整套商品大片
        </h2>
        <p className="text-muted mt-4 max-w-xl text-[15px] leading-relaxed">
          六个 AI 演示方向，展示场景替换、材质保留与商业光影的真实创作思路。
        </p>
      </div>

      <div className="mt-10 grid gap-x-5 gap-y-10 md:grid-cols-2 xl:grid-cols-12">
        {SHOWCASE_CASES.map((item, index) => (
          <article key={item.id} className={`group min-w-0 ${CARD_LAYOUT[index]}`}>
            <button
              type="button"
              onClick={() => onUse(item.prompt)}
              className="block w-full text-left"
              aria-label={`使用${item.title}的创作方向`}
            >
              <span className="relative block overflow-hidden rounded-[16px] border border-white/10 bg-paper">
                <img
                  src={item.image}
                  alt={`${item.title}，${item.category} AI 演示案例`}
                  width={1200}
                  height={900}
                  loading="lazy"
                  decoding="async"
                  className={`w-full object-cover transition-transform duration-500 ease-out group-hover:scale-[1.025] ${
                    index < 2 ? 'aspect-[16/10]' : 'aspect-[4/3]'
                  }`}
                />
                <span className="absolute inset-0 bg-black/0 transition-colors duration-300 group-hover:bg-black/10" />
              </span>
              <span className="mt-4 flex items-start justify-between gap-4">
                <span className="min-w-0">
                  <span className="text-faint block text-[13px]">{item.category}</span>
                  <span className="text-ink mt-1 block text-[18px] font-semibold tracking-[-0.01em]">
                    {item.title}
                  </span>
                  <span className="text-muted mt-1.5 block max-w-md text-[14px] leading-relaxed">
                    {item.description}
                  </span>
                </span>
                <span className="text-muted group-hover:bg-primary mt-1 grid size-9 shrink-0 place-items-center rounded-full border border-white/12 transition-colors group-hover:text-[#15180f]">
                  <ArrowUpRight className="size-4" strokeWidth={1.8} />
                </span>
              </span>
            </button>
          </article>
        ))}
      </div>

      <p className="text-faint mt-10 text-[13px]">本页案例均为 AI 生成演示，用于展示创作方向。</p>
    </section>
  )
}
