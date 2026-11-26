import { useState } from 'react'

import { RATIO_LABELS, type GenerateInput, type Ratio } from '@/api/runs'

const RATIOS = Object.keys(RATIO_LABELS) as Ratio[]
const COUNTS = [1, 2, 4, 6]
const MAX_PROMPT = 800

export default function GenerateForm({
  onSubmit,
  pending,
  defaultPrompt = '',
}: {
  onSubmit: (input: GenerateInput) => void
  pending: boolean
  defaultPrompt?: string
}) {
  const [prompt, setPrompt] = useState(defaultPrompt)
  const [ratio, setRatio] = useState<Ratio>('1:1')
  const [count, setCount] = useState(4)
  const [negative, setNegative] = useState('')
  const [advanced, setAdvanced] = useState(false)

  const canSubmit = prompt.trim().length > 0 && !pending

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault()
        if (!canSubmit) return
        onSubmit({
          prompt: prompt.trim(),
          ratio,
          count,
          negative_prompt: negative.trim() || undefined,
        })
      }}
      className="glass rounded-panel relative overflow-hidden p-5 min-[1500px]:p-6"
    >
      <div
        aria-hidden
        className="pointer-events-none absolute -top-24 right-10 h-48 w-72 rounded-full bg-[radial-gradient(closest-side,rgb(91_124_250/0.28),transparent)] blur-xl"
      />

      <div className="relative flex items-start justify-between gap-4">
        <div>
          <h2 className="text-ink text-lg font-semibold">生成画面</h2>
          <p className="text-muted mt-1 text-sm">用文字描述你想要的画面，AI 为你生成高质量图片</p>
        </div>
        <p className="text-brand-strong hidden shrink-0 text-sm italic opacity-80 min-[1500px]:block">
          ✦ 好灵感，看得见。
        </p>
      </div>

      <div className="border-line relative mt-5 rounded-[16px] border bg-black/25">
        <textarea
          rows={3}
          maxLength={MAX_PROMPT}
          value={prompt}
          onChange={(event) => setPrompt(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault()
              event.currentTarget.form?.requestSubmit()
            }
          }}
          placeholder="描述你想要的画面，例如：白色陶瓷马克杯放在浅木色桌面，晨光从左侧照入。回车生成，Shift+Enter 换行"
          aria-label="画面描述"
          className="text-ink placeholder:text-faint h-[116px] w-full resize-none bg-transparent px-4 py-3.5 text-[15px] leading-relaxed outline-none"
        />
        <span className="text-faint absolute right-4 bottom-2.5 text-xs tabular-nums">
          {prompt.length} / {MAX_PROMPT}
        </span>
      </div>

      <div className="mt-4 flex flex-wrap items-center gap-x-5 gap-y-3">
        <Segmented
          label="比例"
          options={RATIOS.map((value) => ({ value, label: value }))}
          value={ratio}
          onChange={setRatio}
        />
        <Segmented
          label="数量"
          options={COUNTS.map((value) => ({ value, label: String(value) }))}
          value={count}
          onChange={setCount}
        />

        <div className="ml-auto flex items-center gap-2.5">
          <button
            type="button"
            onClick={() => setAdvanced((open) => !open)}
            className="border-line text-muted hover:border-line-strong hover:text-ink flex items-center gap-1.5 rounded-[10px] border px-3 py-2 text-[13px] font-medium transition-colors"
          >
            <span aria-hidden className="text-faint">
              ⊘
            </span>
            {advanced ? '收起排除项' : '排除项'}
          </button>
          <button
            type="submit"
            disabled={!canSubmit}
            className="bg-primary glow-primary flex items-center gap-2 rounded-[10px] px-8 py-2.5 text-[15px] font-semibold text-white transition-all duration-150 hover:brightness-110 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-40 disabled:active:scale-100"
          >
            {pending ? '提交中…' : '生成'}
            <span aria-hidden className="text-white/80">
              ✦
            </span>
          </button>
        </div>
      </div>

      <p className="text-faint mt-3 text-center text-xs">
        {pending ? '任务已提交，稍后会跳到候选页' : '回车生成 · Shift+Enter 换行'}
      </p>

      {advanced && (
        <div className="border-line animate-fade-in mt-3 border-t px-1 pt-3">
          <input
            value={negative}
            onChange={(event) => setNegative(event.target.value)}
            placeholder="不希望出现的内容，例如：文字、水印、多余的手"
            aria-label="排除项"
            className="text-ink placeholder:text-faint w-full bg-transparent text-sm outline-none"
          />
        </div>
      )}
    </form>
  )
}

function Segmented<T extends string | number>({
  label,
  options,
  value,
  onChange,
}: {
  label: string
  options: { value: T; label: string }[]
  value: T
  onChange: (value: T) => void
}) {
  return (
    <div className="flex items-center gap-2">
      <span className="text-muted shrink-0 text-sm">{label}</span>
      <div className="flex items-center gap-1.5">
        {options.map((option) => (
          <button
            key={option.value}
            type="button"
            onClick={() => onChange(option.value)}
            aria-pressed={option.value === value}
            className={`rounded-[9px] px-3 py-1.5 text-[13px] font-medium transition-all duration-150 active:scale-95 ${
              option.value === value
                ? 'border-brand/60 bg-brand/85 border text-white shadow-[0_6px_18px_-8px_rgb(91_124_250/0.9)]'
                : 'border-line text-muted hover:border-line-strong hover:text-ink border'
            }`}
          >
            {option.label}
          </button>
        ))}
      </div>
    </div>
  )
}
