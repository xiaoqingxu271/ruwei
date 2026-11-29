import { ArrowUpRight, SlidersHorizontal } from 'lucide-react'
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
      className="relative"
    >
      <div className="border-line-strong focus-within:border-brand/70 rounded-[20px] border bg-paper p-4 transition-colors sm:p-5">
        <div className="mb-2 flex items-center justify-between gap-4 px-1">
          <label htmlFor="generation-prompt" className="text-muted text-[13px] font-medium">
            描述画面
          </label>
          <span className="text-faint text-[12px] tabular-nums">{prompt.length} / {MAX_PROMPT}</span>
        </div>
        <textarea
          id="generation-prompt"
          rows={4}
          maxLength={MAX_PROMPT}
          value={prompt}
          onChange={(event) => setPrompt(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault()
              event.currentTarget.form?.requestSubmit()
            }
          }}
          placeholder="例如：白色陶瓷马克杯放在浅木色桌面，晨光从左侧照入，背景自然虚化"
          className="text-ink placeholder:text-faint caret-brand min-h-[132px] w-full resize-none bg-transparent px-1 py-2 text-[16px] leading-relaxed outline-none"
        />

        <div className="border-line mt-2 flex flex-wrap items-center gap-x-5 gap-y-3 border-t px-1 pt-4">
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
              aria-expanded={advanced}
              onClick={() => setAdvanced((open) => !open)}
              className="border-line text-muted hover:border-line-strong hover:text-ink flex items-center gap-2 rounded-[10px] border px-3 py-2 text-[13px] font-medium transition-colors"
            >
              <SlidersHorizontal className="size-4" strokeWidth={1.7} />
              {advanced ? '收起' : '排除项'}
            </button>
            <button
              type="submit"
              disabled={!canSubmit}
              className="bg-primary flex items-center gap-2 rounded-[10px] px-5 py-2.5 text-[14px] font-semibold whitespace-nowrap text-[#15180f] transition-all duration-150 hover:bg-[#e8ffa5] active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-40 disabled:active:scale-100 sm:px-6"
            >
              {pending ? '提交中' : `生成 ${count} 张候选`}
              {!pending && <ArrowUpRight className="size-4" strokeWidth={1.9} />}
            </button>
          </div>
        </div>

        {advanced && (
          <div className="border-line animate-fade-in mt-4 border-t px-1 pt-4">
            <label htmlFor="negative-prompt" className="text-muted mb-2 block text-[13px] font-medium">
              不希望出现的内容
            </label>
            <input
              id="negative-prompt"
              value={negative}
              onChange={(event) => setNegative(event.target.value)}
              placeholder="例如：文字、水印、多余的手"
              className="border-line bg-soft text-ink placeholder:text-faint focus:border-brand/60 caret-brand w-full rounded-[10px] border px-3.5 py-2.5 text-sm outline-none transition-colors"
            />
          </div>
        )}
      </div>

      <p className="text-faint mt-3 text-center text-[12px]">
        {pending ? '任务已提交，稍后会跳到候选页' : '回车生成 · Shift + Enter 换行'}
      </p>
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
    <div className="flex min-w-0 items-center gap-2" role="group" aria-label={label}>
      <span className="text-muted shrink-0 text-[13px]">{label}</span>
      <div className="flex flex-wrap gap-1.5">
        {options.map((option) => (
          <button
            key={option.value}
            type="button"
            onClick={() => onChange(option.value)}
            aria-pressed={option.value === value}
            className={`rounded-[8px] px-2.5 py-1.5 text-[12px] font-medium transition-colors ${
              option.value === value
                ? 'bg-primary text-[#15180f]'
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
