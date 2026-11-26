import type { RefObject } from 'react'

function AttachIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" className="size-4" aria-hidden>
      <path
        d="M12 16V4m0 0L7.5 8.5M12 4l4.5 4.5"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <path
        d="M4.5 15.5v2.7A1.8 1.8 0 0 0 6.3 20h11.4a1.8 1.8 0 0 0 1.8-1.8v-2.7"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinecap="round"
      />
    </svg>
  )
}

function SubmitIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" className="size-4" aria-hidden>
      <path
        d="M5 12h13M13 6.5l5.5 5.5L13 17.5"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  )
}

/**
 * 需求输入面板：受控组件，只负责采集与提交，不关心提交后去哪。
 * Enter 提交、Shift + Enter 换行，与主流对话式产品保持一致。
 */
export default function PromptComposer({
  value,
  onChange,
  onSubmit,
  onAttach,
  submitLabel,
  placeholder,
  inputRef,
}: {
  value: string
  onChange: (value: string) => void
  onSubmit: () => void
  onAttach: () => void
  submitLabel: string
  placeholder: string
  inputRef?: RefObject<HTMLTextAreaElement | null>
}) {
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit()
      }}
      className="from-white/30 via-brand/50 to-accent/40 relative rounded-[20px] bg-linear-to-br p-px shadow-[0_30px_90px_-32px_rgb(79_123_255/0.75)]"
    >
      <div className="rounded-[19px] bg-[#0b101f]/95 p-2.5 backdrop-blur-xl">
        <textarea
          ref={inputRef}
          rows={3}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault()
              onSubmit()
            }
          }}
          placeholder={placeholder}
          aria-label="描述你想要的商品物料"
          className="text-ink placeholder:text-faint w-full resize-none bg-transparent px-4 pt-3 pb-1 text-[15px] leading-relaxed outline-none"
        />

        <div className="flex flex-wrap items-center justify-between gap-3 px-2 pb-1">
          <button
            type="button"
            onClick={onAttach}
            className="border-line text-muted hover:border-line-strong hover:text-ink flex items-center gap-2 rounded-[10px] border bg-white/[0.03] px-3.5 py-2 text-[13px] font-medium transition-colors"
          >
            <AttachIcon />
            上传商品图
          </button>

          <div className="flex items-center gap-4">
            <span className="text-faint hidden text-xs sm:block">
              Enter 发送 · Shift + Enter 换行
            </span>
            <button
              type="submit"
              className="bg-primary glow-primary flex items-center gap-2 rounded-[10px] px-5 py-2.5 text-sm font-semibold text-white transition-all duration-150 hover:brightness-110 active:scale-[0.98]"
            >
              {submitLabel}
              <SubmitIcon />
            </button>
          </div>
        </div>
      </div>
    </form>
  )
}
