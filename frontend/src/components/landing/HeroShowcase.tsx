/**
 * 首屏左右两块悬浮的工作台窗口，纯样式绘制，不依赖截图资源。
 * 窄屏隐藏，宽屏作为背景装饰出现。
 */

const TOOLS = ['⊞', '◐', '⌁', '▤', 'T', '↗', '◫']

function WindowShell({
  title,
  aside,
  children,
  className = '',
}: {
  title: string
  aside?: React.ReactNode
  children: React.ReactNode
  className?: string
}) {
  return (
    <div
      className={`overflow-hidden rounded-[18px] border border-white/12 bg-[#0d1222]/95 shadow-[0_0_70px_-12px_rgb(91_124_250/0.4),0_50px_120px_-40px_rgb(0_0_0/0.9)] backdrop-blur-xl ${className}`}
      aria-hidden
    >
      <div className="border-line/70 flex items-center gap-2 border-b px-3.5 py-2.5">
        <span className="flex gap-1">
          <span className="size-1.5 rounded-full bg-white/25" />
          <span className="size-1.5 rounded-full bg-white/25" />
          <span className="size-1.5 rounded-full bg-white/25" />
        </span>
        <span className="text-muted ml-1 flex-1 truncate text-[11px] tracking-wide">{title}</span>
        {aside}
      </div>
      {children}
    </div>
  )
}

/** 商品占位：用渐变与几何形状画出手表 / 香水瓶，避免引用真实图片。 */
function ProductMock({ kind }: { kind: 'watch' | 'perfume' }) {
  return (
    <div className="relative size-full overflow-hidden bg-[radial-gradient(80%_80%_at_30%_20%,#223047,#0a0f1c_70%)]">
      <div className="absolute inset-0 bg-[linear-gradient(160deg,rgb(255_255_255/0.08),transparent_55%)]" />
      {kind === 'watch' ? (
        <div className="absolute inset-0 grid place-items-center">
          <div className="relative">
            <span className="absolute top-1/2 left-1/2 h-[150px] w-9 -translate-x-1/2 -translate-y-1/2 rotate-[18deg] rounded-[10px] bg-[#2c2a2b]" />
            <span className="relative grid size-[74px] place-items-center rounded-full bg-[radial-gradient(circle_at_35%_30%,#c9d3e6,#5b6a85_55%,#1d2536)] shadow-[0_18px_30px_-12px_rgb(0_0_0/0.8)] ring-4 ring-[#141a2a]">
              <span className="grid size-[54px] place-items-center rounded-full bg-[#0b1120]">
                <span className="h-px w-4 bg-white/50" />
                <span className="absolute h-3 w-px translate-y-[-6px] bg-white/50" />
              </span>
            </span>
          </div>
        </div>
      ) : (
        <div className="absolute inset-0 grid place-items-center">
          <div className="w-[58px] rounded-[6px] bg-[linear-gradient(160deg,#e9c98f,#b98a44_60%,#8a5f26)] p-[1px] shadow-[0_20px_40px_-14px_rgb(201_155_74/0.7)]">
            <div className="h-[74px] rounded-[5px] bg-[linear-gradient(150deg,rgb(255_255_255/0.55),rgb(255_255_255/0.08))] backdrop-blur-sm" />
          </div>
          <span className="absolute top-[26%] h-3 w-3 rounded-[2px] bg-[#11151f]" />
          <span className="absolute top-[33%] h-1 w-8 rounded bg-white/65" />
        </div>
      )}
    </div>
  )
}

export function EditorWindow() {
  return (
    <WindowShell title="修图工作台" className="w-[320px]">
      <div className="border-line/60 flex items-center gap-2 border-b px-3 py-2 text-[13px] text-[#7f8aa8]">
        {TOOLS.map((tool) => (
          <span key={tool} className="grid size-5 place-items-center rounded bg-white/[0.04]">
            {tool}
          </span>
        ))}
      </div>

      <div className="flex gap-2 p-3">
        <div className="h-[196px] flex-1 overflow-hidden rounded-[10px]">
          <ProductMock kind="watch" />
        </div>
        <div className="w-[86px] space-y-1.5">
          {[
            { name: '主体', tone: 'bg-brand/70' },
            { name: '背景', tone: 'bg-white/25' },
            { name: '细节', tone: 'bg-accent/60' },
          ].map((layer) => (
            <div
              key={layer.name}
              className="border-line/70 flex items-center gap-1.5 rounded-[7px] border bg-white/[0.03] px-2 py-1.5"
            >
              <span className={`size-3 rounded-[3px] ${layer.tone}`} />
              <span className="text-[#8f9ab4] text-[10px]">{layer.name}</span>
            </div>
          ))}
        </div>
      </div>

      <div className="flex gap-1.5 px-3 pb-3">
        {[0, 1, 2, 3].map((index) => (
          <span
            key={index}
            className={`h-9 flex-1 overflow-hidden rounded-[6px] ${
              index === 0 ? 'ring-brand/70 ring-1' : 'opacity-70'
            }`}
          >
            <ProductMock kind={index % 2 ? 'perfume' : 'watch'} />
          </span>
        ))}
      </div>
    </WindowShell>
  )
}

export function ResultWindow() {
  return (
    <WindowShell
      title="生成结果"
      aside={<span className="text-[10px] text-[#6f7a95]">已生成</span>}
      className="w-[348px]"
    >
      <div className="flex gap-2 p-3">
        <div className="h-[164px] flex-1 overflow-hidden rounded-[10px]">
          <ProductMock kind="perfume" />
        </div>
        <div className="w-[96px] space-y-2">
          <p className="text-[10px] text-[#7f8aa8]">参数设置</p>
          {[
            { label: '风格', value: '商业摄影' },
            { label: '比例', value: '1:1' },
            { label: '数量', value: '4' },
          ].map((item) => (
            <div key={item.label} className="rounded-[6px] bg-white/[0.05] px-2 py-1.5">
              <p className="text-[9px] text-[#5f6a84]">{item.label}</p>
              <p className="text-[10px] text-[#c7cfdf]">{item.value}</p>
            </div>
          ))}
        </div>
      </div>

      <div className="flex gap-1.5 px-3">
        {[0, 1, 2, 3].map((index) => (
          <span key={index} className="h-11 flex-1 overflow-hidden rounded-[6px]">
            <ProductMock kind={index % 2 ? 'watch' : 'perfume'} />
          </span>
        ))}
      </div>

      <p className="text-[10px] text-[#5f6a84] px-3 py-2.5">已为你生成 4 组候选方案</p>
    </WindowShell>
  )
}
