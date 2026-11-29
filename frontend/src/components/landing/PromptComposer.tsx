import { ArrowUpRight, Upload } from 'lucide-react'
import { useId, type RefObject } from 'react'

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
  const inputId = useId()

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit()
      }}
      className="focus-within:border-brand/70 relative rounded-[18px] border border-white/20 bg-[#171916]/90 p-3 shadow-[0_28px_80px_-24px_rgb(0_0_0/0.85)] backdrop-blur-xl transition-colors"
    >
      <label htmlFor={inputId} className="text-muted mb-1 block px-2 pt-1 text-[13px] font-medium">
        描述你的商品画面
      </label>
      <textarea
        id={inputId}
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
        className="text-ink placeholder:text-faint caret-brand w-full resize-none bg-transparent px-2 pt-2 pb-3 text-[15px] leading-relaxed outline-none"
      />

      <div className="flex flex-wrap items-center justify-between gap-3 px-1 pb-0.5">
        <button
          type="button"
          onClick={onAttach}
          className="border-line text-muted hover:border-line-strong hover:text-ink flex items-center gap-2 rounded-[10px] border bg-white/[0.025] px-3 py-2 text-[13px] font-medium transition-colors"
        >
          <Upload className="size-4" strokeWidth={1.8} />
          上传商品图
        </button>

        <div className="ml-auto flex items-center gap-4">
          <span className="text-faint hidden text-[12px] xl:block">Enter 发送 · Shift + Enter 换行</span>
          <button
            type="submit"
            className="bg-primary flex items-center gap-2 rounded-[10px] px-5 py-2.5 text-sm font-semibold whitespace-nowrap text-[#15180f] transition-all duration-150 hover:bg-[#e8ffa5] active:scale-[0.98]"
          >
            {submitLabel}
            <ArrowUpRight className="size-4" strokeWidth={1.9} />
          </button>
        </div>
      </div>
    </form>
  )
}
