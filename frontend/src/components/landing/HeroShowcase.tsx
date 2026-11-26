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
      className={`overflow-hidden rounded-[18px] border border-white/10 bg-[#15171a] shadow-[0_40px_110px_-40px_rgb(0_0_0/0.95)] ${className}`}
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

/** 首屏商品使用真实商业摄影，缩略图复用同组素材模拟候选结果。 */
function ProductMock({ kind }: { kind: 'watch' | 'perfume' }) {
  return (
    <div className="relative size-full overflow-hidden bg-paper">
      <img
        src={kind === 'watch' ? '/showcase/watch.jpg' : '/showcase/perfume.jpg'}
        alt=""
        className="size-full object-cover"
      />
      <div className="pointer-events-none absolute inset-0 bg-[linear-gradient(160deg,rgb(255_255_255/0.06),transparent_50%,rgb(5_8_16/0.12))]" />
    </div>
  )
}

export function EditorWindow() {
  return (
    <WindowShell title="修图工作台" className="w-[380px] -rotate-3">
      <div className="border-line/60 flex items-center gap-2 border-b px-3 py-2 text-[13px] text-muted">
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
            { name: '主体', tone: 'bg-white/70' },
            { name: '背景', tone: 'bg-white/30' },
            { name: '细节', tone: 'bg-white/45' },
          ].map((layer) => (
            <div
              key={layer.name}
              className="border-line/70 flex items-center gap-1.5 rounded-[7px] border bg-white/[0.03] px-2 py-1.5"
            >
              <span className={`size-3 rounded-[3px] ${layer.tone}`} />
              <span className="text-faint text-[10px]">{layer.name}</span>
            </div>
          ))}
        </div>
      </div>

      <div className="flex gap-1.5 px-3 pb-3">
        {[0, 1, 2, 3].map((index) => (
          <span
            key={index}
            className={`h-9 flex-1 overflow-hidden rounded-[6px] ${
              index === 0 ? 'ring-1 ring-white/60' : 'opacity-70'
            }`}
          >
            <ProductMock kind="watch" />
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
      aside={<span className="text-[10px] text-faint">已生成</span>}
      className="w-[400px] rotate-3"
    >
      <div className="flex gap-2 p-3">
        <div className="h-[164px] flex-1 overflow-hidden rounded-[10px]">
          <ProductMock kind="perfume" />
        </div>
        <div className="w-[96px] space-y-2">
          <p className="text-[10px] text-muted">参数设置</p>
          {[
            { label: '风格', value: '商业摄影' },
            { label: '比例', value: '1:1' },
            { label: '数量', value: '4' },
          ].map((item) => (
            <div key={item.label} className="rounded-[6px] bg-white/[0.05] px-2 py-1.5">
              <p className="text-[9px] text-faint">{item.label}</p>
              <p className="text-[10px] text-ink">{item.value}</p>
            </div>
          ))}
        </div>
      </div>

      <div className="flex gap-1.5 px-3">
        {[0, 1, 2, 3].map((index) => (
          <span key={index} className="h-11 flex-1 overflow-hidden rounded-[6px]">
            <ProductMock kind="perfume" />
          </span>
        ))}
      </div>

      <p className="text-[10px] text-faint px-3 py-2.5">已为你生成 4 组候选方案</p>
    </WindowShell>
  )
}
