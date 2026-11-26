export default function CanvasHint({ mode, text }: { mode: string; text: string | null }) {
  if (!text) return null

  return (
    <p
      // 按模式换 key：切模式重播入场动画，同一模式内刷新百分比不打断
      key={mode}
      className="shadow-control animate-pop pointer-events-none absolute top-3 left-1/2 z-10 -translate-x-1/2 rounded-full border border-white/10 bg-black/70 px-3.5 py-1.5 text-xs text-white/90 backdrop-blur"
    >
      {text}
    </p>
  )
}
