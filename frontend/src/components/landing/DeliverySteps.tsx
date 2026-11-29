const STEPS = [
  { title: '描述需求', desc: '上传商品图或输入文字，说清场景与尺寸。' },
  { title: '挑选方向', desc: '从候选结果里选中最合适的一张。' },
  { title: '局部精修', desc: '点选主体下指令，选区外保持不动。' },
  { title: '导出物料', desc: '按投放渠道一次导出全部尺寸。' },
]

export default function DeliverySteps() {
  return (
    <section id="steps" className="border-line scroll-mt-24 border-t">
      <div className="mx-auto max-w-[1440px] px-5 py-20 sm:px-8 lg:py-24">
        <h2 className="text-ink text-[32px] font-semibold tracking-[-0.03em] sm:text-[40px]">
          四步，从想法到交付
        </h2>
        <div className="mt-10 grid gap-8 sm:grid-cols-2 lg:grid-cols-4 lg:gap-6">
          {STEPS.map((step, index) => (
            <div key={step.title} className="border-line-strong border-t pt-5">
              <span className="text-brand text-[13px] font-semibold tabular-nums">
                {String(index + 1).padStart(2, '0')}
              </span>
              <h3 className="text-ink mt-5 text-[18px] font-semibold">{step.title}</h3>
              <p className="text-muted mt-2 max-w-[260px] text-[14px] leading-relaxed">{step.desc}</p>
            </div>
          ))}
        </div>
      </div>
    </section>
  )
}
