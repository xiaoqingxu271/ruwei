import { useRef, useState } from 'react'

import { EditorWindow, ResultWindow } from './HeroShowcase'
import PromptComposer from './PromptComposer'

const SCENARIOS = [
  {
    label: '商品主图',
    prompt: '把这件商品放在纯白背景上，居中构图，柔和顶光，边缘干净，输出 1:1 主图。',
  },
  {
    label: '场景氛围图',
    prompt: '把商品放到温暖的木质桌面场景，侧逆光、浅景深，保留商品原有材质与颜色。',
  },
  {
    label: '模特上身',
    prompt: '生成模特手持该商品的半身展示图，简洁室内背景、自然光，商品细节清晰可辨。',
  },
  {
    label: '促销海报',
    prompt: '做一张大促海报：主标题「新品首发」，副标题「限时 8 折」，突出商品，右侧留出文字区。',
  },
  {
    label: '多尺寸物料',
    prompt: '基于这张商品图输出一套投放物料，包含 1:1、4:5、9:16 三个尺寸，主体不被裁切。',
  },
]

const FACTS = ['无需设计经验', '支持 JPG / PNG / WebP', '1:1 / 4:5 / 9:16 一次导出']

export default function LandingHero({
  initialPrompt,
  submitLabel,
  onStart,
}: {
  initialPrompt: string
  submitLabel: string
  onStart: (prompt: string) => void
}) {
  const [prompt, setPrompt] = useState(initialPrompt)
  const inputRef = useRef<HTMLTextAreaElement>(null)

  const pick = (text: string) => {
    setPrompt(text)
    inputRef.current?.focus()
  }

  return (
    <section className="relative isolate overflow-hidden pt-28 pb-14 sm:pt-32">
      <div className="bg-glow absolute inset-x-0 -top-32 h-[720px]" aria-hidden />
      <div className="bg-grid absolute inset-x-0 -top-24 h-[720px] opacity-70" aria-hidden />
      <Stars />

      {/* 左右悬浮窗口：宽屏出现，窄屏让位给标题与输入框 */}
      <div
        className="animate-rise pointer-events-none absolute top-[152px] left-2 hidden origin-top-left scale-[0.72] opacity-90 min-[1360px]:block min-[1500px]:scale-[0.82] min-[1700px]:top-[140px] min-[1700px]:left-[3%] min-[1700px]:scale-100"
        style={{ animationDelay: '300ms' }}
      >
        <EditorWindow />
      </div>
      <div
        className="animate-rise pointer-events-none absolute top-[144px] right-2 hidden origin-top-right scale-[0.72] opacity-90 min-[1360px]:block min-[1500px]:scale-[0.82] min-[1700px]:top-[130px] min-[1700px]:right-[3%] min-[1700px]:scale-100"
        style={{ animationDelay: '380ms' }}
      >
        <ResultWindow />
      </div>

      <div className="relative mx-auto max-w-[860px] px-6 text-center">
        <p
          className="glass text-muted animate-rise inline-flex items-center gap-2 rounded-full px-4 py-1.5 text-[13px]"
          style={{ animationDelay: '40ms' }}
        >
          <span className="bg-brand size-1.5 rounded-full shadow-[0_0_10px_2px_rgb(91_124_250/0.9)]" aria-hidden />
          面向电商运营与内容创作者
        </p>

        <h1
          className="text-ink animate-rise mt-6 text-[38px] leading-[1.14] font-bold tracking-tight text-balance sm:text-[44px] min-[1500px]:text-[54px] min-[1700px]:text-[60px]"
          style={{ animationDelay: '120ms' }}
        >
          一句话，交付
          <span className="relative mx-1.5 inline-block whitespace-nowrap">
            <span
              className="bg-primary absolute inset-x-[-10px] inset-y-[4%] -skew-x-6 rounded-[12px] shadow-[0_18px_50px_-16px_rgb(91_124_250/0.9)]"
              aria-hidden
            />
            <span className="relative text-white">可上架</span>
          </span>
          的商品物料
        </h1>

        <p
          className="text-muted animate-rise mx-auto mt-5 max-w-[640px] text-[15px] leading-relaxed"
          style={{ animationDelay: '200ms' }}
        >
          描述需求即可从零生成，也可上传商品图继续编辑。抠图、换背景、局部精修、扩图、图层拆分与多尺寸导出，全部由智能体自动编排。
        </p>

        <div className="animate-rise mx-auto mt-9 max-w-[780px]" style={{ animationDelay: '280ms' }}>
          <PromptComposer
            value={prompt}
            onChange={setPrompt}
            onSubmit={() => onStart(prompt)}
            onAttach={() => onStart(prompt)}
            submitLabel={submitLabel}
            placeholder="描述你想要的商品图，例：把这双跑鞋放到清晨的城市街道，侧逆光，输出 1:1 主图与 9:16 竖版…"
            inputRef={inputRef}
          />
        </div>

        <div
          className="animate-rise mt-5 flex flex-wrap justify-center gap-2"
          style={{ animationDelay: '360ms' }}
        >
          {SCENARIOS.map((scenario) => (
            <button
              key={scenario.label}
              type="button"
              onClick={() => pick(scenario.prompt)}
              className="glass text-muted hover:border-brand/50 hover:text-ink rounded-full px-3.5 py-1.5 text-[13px] transition-colors"
            >
              {scenario.label}
            </button>
          ))}
        </div>

        <ul
          className="text-faint animate-rise mt-9 flex flex-wrap items-center justify-center gap-x-6 gap-y-2 text-[13px]"
          style={{ animationDelay: '440ms' }}
        >
          {FACTS.map((fact) => (
            <li key={fact} className="flex items-center gap-1.5">
              <span className="bg-success size-1.5 rounded-full" aria-hidden />
              {fact}
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}

/** 首屏星点：位置固定，避免每次渲染抖动。 */
function Stars() {
  const stars = [
    { top: '12%', left: '8%', size: 2 },
    { top: '18%', left: '82%', size: 2 },
    { top: '30%', left: '4%', size: 1 },
    { top: '8%', left: '48%', size: 1 },
    { top: '42%', left: '92%', size: 1 },
    { top: '54%', left: '10%', size: 1 },
    { top: '66%', left: '86%', size: 2 },
    { top: '72%', left: '46%', size: 1 },
  ]
  return (
    <div className="pointer-events-none absolute inset-0" aria-hidden>
      {stars.map((star) => (
        <span
          key={`${star.top}-${star.left}`}
          className="absolute rounded-full bg-white/50"
          style={{
            top: star.top,
            left: star.left,
            width: star.size * 3,
            height: star.size * 3,
            opacity: star.size === 2 ? 0.6 : 0.35,
          }}
        />
      ))}
    </div>
  )
}
