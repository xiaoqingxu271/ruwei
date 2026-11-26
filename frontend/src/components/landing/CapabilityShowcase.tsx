const CAPABILITIES = [
  {
    title: '一句话生成',
    desc: '描述需求即可拿到 4 个候选方向，挑中的那张直接进入编辑。',
    path: 'M4.5 6.8A2.8 2.8 0 0 1 7.3 4h9.4a2.8 2.8 0 0 1 2.8 2.8v6.4a2.8 2.8 0 0 1-2.8 2.8H9.6L5.6 19v-3.2a2.8 2.8 0 0 1-1.1-2.2V6.8Z',
  },
  {
    title: '主体级编辑',
    desc: '点选画面里的任意物体后再下指令，改动被约束在选区内。',
    path: 'M5 9V6.6A1.6 1.6 0 0 1 6.6 5H9m6 0h2.4A1.6 1.6 0 0 1 19 6.6V9m0 6v2.4a1.6 1.6 0 0 1-1.6 1.6H15m-6 0H6.6A1.6 1.6 0 0 1 5 17.4V15M9.2 12h5.6',
  },
  {
    title: '语义图层',
    desc: '主体、背景、文字自动分层，任意物体也可按需独立成层。',
    path: 'M12 3.5 20 8l-8 4.5L4 8l8-4.5ZM4 12.2l8 4.5 8-4.5M4 16.4l8 4.5 8-4.5',
  },
  {
    title: '物料包交付',
    desc: '1:1、4:5、9:16 尺寸一次导出，主体不裁切，直接上架。',
    path: 'M12 2.8 20.2 7v10L12 21.2 3.8 17V7L12 2.8ZM3.8 7 12 11.4 20.2 7M12 11.4V21',
  },
]

export default function CapabilityShowcase() {
  return (
    <section id="features" className="mx-auto max-w-[1400px] px-7 pt-10 pb-4 min-[1600px]:px-10">
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {CAPABILITIES.map((item) => (
          <article
            key={item.title}
            className="glass group rounded-[18px] p-5 transition-colors hover:border-white/15"
          >
            <div className="flex items-start gap-4">
              <span className="bg-primary/15 text-brand-strong group-hover:bg-primary group-hover:text-white grid size-11 shrink-0 place-items-center rounded-[12px] transition-colors">
                <svg viewBox="0 0 24 24" fill="none" className="size-5" aria-hidden>
                  <path
                    d={item.path}
                    stroke="currentColor"
                    strokeWidth="1.6"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  />
                </svg>
              </span>
              <div className="min-w-0">
                <h3 className="text-ink text-[15px] font-semibold">{item.title}</h3>
                <p className="text-faint mt-1.5 text-[13px] leading-relaxed">{item.desc}</p>
              </div>
            </div>
          </article>
        ))}
      </div>
    </section>
  )
}
