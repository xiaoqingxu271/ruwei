import { useRef, useState } from 'react'

import { ACCEPTED_TYPES } from '@/api/assets'
import { checkFile } from '@/hooks/useAssets'

type Props = {
  onFile: (file: File) => void
  disabled?: boolean
  hint?: string
  multiple?: boolean
  /** 窄容器（如批量页左栏）里竖排，避免文字被右侧按钮挤成细条 */
  compact?: boolean
}

export default function ImageDropzone({ onFile, disabled, hint, multiple, compact }: Props) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [dragging, setDragging] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const accept = (file: File | undefined) => {
    if (!file) return
    const problem = checkFile(file)
    setError(problem)
    if (!problem) onFile(file)
  }

  return (
    <div>
      <button
        type="button"
        disabled={disabled}
        onClick={() => inputRef.current?.click()}
        onDragOver={(event) => {
          event.preventDefault()
          setDragging(true)
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={(event) => {
          event.preventDefault()
          setDragging(false)
          const files = Array.from(event.dataTransfer.files)
          if (multiple) files.forEach((file) => accept(file))
          else accept(files[0])
        }}
        className={`group border-line-strong/70 hover:border-line-strong flex w-full rounded-[18px] border border-dashed bg-white/[0.02] transition-colors disabled:opacity-50 ${
          dragging ? 'border-white/45 bg-white/[0.06]' : ''
        } ${
          compact
            ? 'flex-col items-center gap-2 px-4 py-6 text-center'
            : 'flex-col items-center gap-3 px-5 py-8 text-center sm:flex-row sm:gap-4 sm:px-8 sm:py-9 sm:text-left'
        }`}
      >
        <span
          className={`bg-soft text-muted group-hover:text-ink grid shrink-0 place-items-center rounded-full transition-colors ${
            compact ? 'size-10' : 'size-12'
          }`}
        >
          <svg viewBox="0 0 24 24" fill="none" className={compact ? 'size-5' : 'size-6'} aria-hidden>
            <path
              d="M7.4 18.5a4.4 4.4 0 0 1-.6-8.76 6 6 0 0 1 11.53 1.5 3.7 3.7 0 0 1-.93 7.26H7.4Z"
              stroke="currentColor"
              strokeWidth="1.6"
              strokeLinejoin="round"
            />
            <path
              d="M12 10.8v5.4m0 0-2.1-2.1M12 16.2l2.1-2.1"
              stroke="currentColor"
              strokeWidth="1.6"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        </span>

        <span className={`min-w-0 ${compact ? '' : 'sm:flex-1 sm:text-left'}`}>
          <span className="text-ink block text-[15px] font-medium">
            {disabled ? '上传中…' : multiple ? '拖入多张图片，或点击选择' : '拖入图片，或点击选择'}
          </span>
          <span className="text-faint mt-0.5 block text-[13px] text-balance">
            {hint ?? 'JPG / PNG / WebP，单张不超过 20 MB'}
          </span>
        </span>

        {!compact && (
          <span className="border-line text-muted group-hover:text-ink hidden shrink-0 rounded-[10px] border px-4 py-2 text-[13px] font-medium transition-colors sm:block">
            选择图片
          </span>
        )}
      </button>

      <input
        ref={inputRef}
        type="file"
        accept={ACCEPTED_TYPES.join(',')}
        multiple={multiple}
        hidden
        onChange={(event) => {
          const files = Array.from(event.target.files ?? [])
          if (multiple) files.forEach((file) => accept(file))
          else accept(files[0])
          event.target.value = ''
        }}
      />

      {error && <p className="text-danger mt-2 text-sm">{error}</p>}
    </div>
  )
}
