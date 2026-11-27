const STEPS = [
  { title: '描述需求', desc: '上传商品图或输入文字，说清场景与尺寸。' },
  { title: '挑选方向', desc: '从 4 组候选里选中最合适的一张。' },
  { title: '局部精修', desc: '点选主体下指令，选区外保持不动。' },
  { title: '导出物料', desc: '按投放渠道一次导出全部尺寸。' },
]

export default function DeliverySteps() {
  return (
    <section id="steps" className="mx-auto max-w-[1400px] px-7 py-10 min-[1600px]:px-10">
      <h2 className="text-ink text-[28px] font-semibold tracking-tight sm:text-[32px]">
        四步交付
      </h2>

      <div className="glass relative mt-5 overflow-hidden rounded-[22px] p-4">
        <div className="relative grid gap-4 xl:grid-cols-[1.35fr_0.85fr]">
          <div className="grid gap-3 sm:grid-cols-2">
            {STEPS.map((step, index) => (
              <div key={step.title} className="relative">
                <div className="border-line/70 flex h-full gap-3 rounded-[16px] border bg-white/[0.02] p-3.5">
                  <StepVisual index={index} />
                  <div className="min-w-0 flex-1">
                    <span className="text-muted text-[13px] font-semibold tabular-nums">
                      {String(index + 1).padStart(2, '0')}
                    </span>
                    <h3 className="text-ink mt-0.5 text-[15px] font-semibold">{step.title}</h3>
                    <p className="text-faint mt-1 text-[13px] leading-relaxed">{step.desc}</p>
                  </div>
                </div>
              </div>
            ))}
          </div>

          <div className="relative min-h-[240px] overflow-hidden rounded-[16px] border border-white/10">
            <img
              src="/showcase/perfume.jpg"
              alt="香水商品场景氛围图"
              loading="lazy"
              decoding="async"
              className="absolute inset-0 size-full object-cover"
            />
            <div className="absolute inset-0 bg-linear-to-t from-black/85 via-transparent to-transparent" />
            <div className="absolute right-5 bottom-5 left-5">
              <span className="rounded-full border border-white/15 bg-black/25 px-3 py-1 text-[12px] text-white/85 backdrop-blur-md">
                场景氛围图
              </span>
              <p className="mt-2.5 text-[17px] font-semibold text-white">
                从一句描述，到可直接投放的商品场景
              </p>
            </div>
          </div>
        </div>
      </div>
    </section>
  )
}

/** 四步各自的小示意图：上传、候选、选区、多尺寸，纯样式绘制。 */
function StepVisual({ index }: { index: number }) {
  if (index === 0) {
    return (
      <div
        aria-hidden
        className="border-line/80 grid size-[72px] shrink-0 place-items-center rounded-[10px] border border-dashed bg-white/[0.02]"
      >
        <span className="text-muted text-xl leading-none">＋</span>
      </div>
    )
  }

  if (index === 1) {
    return (
      <div aria-hidden className="flex size-[72px] shrink-0 flex-col justify-center gap-1">
        <span className="h-[26px] rounded-[6px] bg-white/[0.07]" />
        <span className="h-[26px] rounded-[6px] bg-white/10 ring-1 ring-white/55" />
      </div>
    )
  }

  if (index === 2) {
    return (
      <div
        aria-hidden
        className="relative size-[72px] shrink-0 overflow-hidden rounded-[10px] bg-[radial-gradient(80%_80%_at_30%_20%,#2a2c2f,#131416_72%)]"
      >
        <span className="absolute inset-3 rounded-[4px] bg-[linear-gradient(150deg,#b9bec3,#4a4f54)] opacity-80" />
        <span className="border-line-strong absolute top-2.5 left-2.5 h-9 w-9 rounded-[4px] border border-dashed" />
      </div>
    )
  }

  return (
    <div aria-hidden className="flex size-[72px] shrink-0 items-end justify-center gap-1">
      <span className="border-line/80 h-12 w-12 rounded-[5px] border bg-white/[0.14]" />
      <span className="border-line/80 h-12 w-[38px] rounded-[5px] border bg-white/[0.09]" />
      <span className="border-line/80 h-12 w-[26px] rounded-[5px] border bg-white/[0.05]" />
    </div>
  )
}
