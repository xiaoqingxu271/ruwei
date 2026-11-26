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
        <div
          aria-hidden
          className="pointer-events-none absolute -top-32 right-0 h-64 w-[560px] rounded-full bg-[radial-gradient(closest-side,rgb(168_85_247/0.18),transparent)] blur-2xl"
        />

        <div className="relative grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          {STEPS.map((step, index) => (
            <div key={step.title} className="relative">
              <div className="border-line/70 flex h-full gap-3 rounded-[16px] border bg-white/[0.02] p-3.5">
                <StepVisual index={index} />
                <div className="min-w-0 flex-1">
                  <span className="text-brand-strong text-[13px] font-semibold tabular-nums">
                    {String(index + 1).padStart(2, '0')}
                  </span>
                  <h3 className="text-ink mt-0.5 text-[15px] font-semibold">{step.title}</h3>
                  <p className="text-faint mt-1 text-[13px] leading-relaxed">{step.desc}</p>
                </div>
              </div>

              {index < STEPS.length - 1 && (
                <span
                  aria-hidden
                  className="text-faint absolute top-1/2 -right-3 hidden -translate-y-1/2 text-lg xl:block"
                >
                  ›
                </span>
              )}
            </div>
          ))}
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
        <span className="text-brand-strong text-xl leading-none">＋</span>
      </div>
    )
  }

  if (index === 1) {
    return (
      <div aria-hidden className="flex size-[72px] shrink-0 flex-col justify-center gap-1">
        <span className="from-brand/55 to-accent/35 h-[26px] rounded-[6px] bg-linear-to-br" />
        <span className="h-[26px] rounded-[6px] bg-white/10 ring-1 ring-[#8aa4ff]/60" />
      </div>
    )
  }

  if (index === 2) {
    return (
      <div
        aria-hidden
        className="relative size-[72px] shrink-0 overflow-hidden rounded-[10px] bg-[radial-gradient(80%_80%_at_30%_20%,#223047,#0a0f1c_70%)]"
      >
        <span className="absolute inset-3 rounded-[4px] bg-[linear-gradient(150deg,#c9d3e6,#3c4a63)] opacity-80" />
        <span className="border-brand absolute top-2.5 left-2.5 h-9 w-9 rounded-[4px] border border-dashed" />
      </div>
    )
  }

  return (
    <div aria-hidden className="flex size-[72px] shrink-0 items-end justify-center gap-1">
      <span className="border-line/80 h-12 w-12 rounded-[5px] border bg-[linear-gradient(150deg,rgb(91_124_250/0.45),rgb(91_124_250/0.08))]" />
      <span className="border-line/80 h-12 w-[38px] rounded-[5px] border bg-[linear-gradient(150deg,rgb(164_139_255/0.45),rgb(164_139_255/0.08))]" />
      <span className="border-line/80 h-12 w-[26px] rounded-[5px] border bg-[linear-gradient(150deg,rgb(34_211_238/0.35),rgb(34_211_238/0.06))]" />
    </div>
  )
}
