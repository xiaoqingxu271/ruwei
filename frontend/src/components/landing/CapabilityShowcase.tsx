import { Layers3, Proportions, Scan } from 'lucide-react'

import BeforeAfter from '@/components/landing/BeforeAfter'
import { SHOWCASE_CASES } from '@/lib/showcase'

const CAPABILITIES = [
  {
    title: '主体级编辑',
    description: '点选物体后再下指令，选区外保持不动。',
    icon: Scan,
  },
  {
    title: '语义图层',
    description: '主体、背景与文字独立成层，继续精修。',
    icon: Layers3,
  },
  {
    title: '多尺寸交付',
    description: '按投放渠道导出，主体构图不被破坏。',
    icon: Proportions,
  },
]

export default function CapabilityShowcase() {
  const perfume = SHOWCASE_CASES.find((item) => item.id === 'perfume')!
  const coffee = SHOWCASE_CASES.find((item) => item.id === 'coffee')!

  return (
    <section id="features" className="border-line scroll-mt-24 border-t">
      <div className="mx-auto max-w-[1440px] px-5 py-20 sm:px-8 lg:py-28">
        <div className="mx-auto max-w-2xl text-center">
          <h2 className="text-ink text-[32px] leading-tight font-semibold tracking-[-0.03em] text-balance sm:text-[44px]">
            改的是画面，不变的是商品
          </h2>
          <p className="text-muted mx-auto mt-5 max-w-xl text-[15px] leading-relaxed">
            从氛围替换到局部精修，始终围绕商品主体进行，不让创意破坏材质与细节。
          </p>
        </div>

        <div className="mx-auto mt-12 max-w-[1120px]">
          <BeforeAfter
            original={perfume.original!}
            result={perfume.image}
            title={perfume.title}
            compact
          />
        </div>

        <div className="mx-auto mt-12 grid max-w-[1120px] gap-8 sm:grid-cols-3">
          {CAPABILITIES.map((item) => (
            <div key={item.title} className="border-line-strong border-t pt-5">
              <item.icon className="text-brand size-5" strokeWidth={1.7} />
              <h3 className="text-ink mt-4 text-[16px] font-semibold">{item.title}</h3>
              <p className="text-muted mt-1.5 text-[14px] leading-relaxed">{item.description}</p>
            </div>
          ))}
        </div>

        <div className="mt-24 lg:mt-32">
          <div className="max-w-xl">
            <h2 className="text-ink text-[32px] leading-tight font-semibold tracking-[-0.03em] text-balance sm:text-[44px]">
              一次创作，适配每个投放位置
            </h2>
            <p className="text-muted mt-4 text-[15px] leading-relaxed">
              同一画面按渠道重新组织构图，而不是简单裁掉商品。
            </p>
          </div>

          <div className="mt-12 grid grid-cols-3 items-end gap-3 sm:gap-6 lg:gap-10">
            {[
              { label: '商品主图', ratio: '1:1', className: 'aspect-square' },
              { label: '详情页', ratio: '4:5', className: 'aspect-[4/5]' },
              { label: '竖版投放', ratio: '9:16', className: 'aspect-[9/16]' },
            ].map((item, index) => (
              <figure key={item.ratio} className={index === 1 ? 'pb-6 sm:pb-10' : ''}>
                <div className={`overflow-hidden rounded-[14px] border border-white/10 bg-paper ${item.className}`}>
                  <img
                    src={coffee.image}
                    alt={`${item.ratio} ${item.label}构图演示`}
                    width={1200}
                    height={900}
                    loading="lazy"
                    className="size-full object-cover"
                  />
                </div>
                <figcaption className="mt-3 flex items-baseline justify-between gap-2">
                  <span className="text-muted text-[13px]">{item.label}</span>
                  <span className="text-ink text-[13px] font-medium tabular-nums">{item.ratio}</span>
                </figcaption>
              </figure>
            ))}
          </div>
        </div>
      </div>
    </section>
  )
}
