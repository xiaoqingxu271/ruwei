import BrandMark from '@/components/BrandMark'

export default function LandingFooter() {
  return (
    <footer className="border-line/70 border-t">
      <div className="text-faint mx-auto flex max-w-[1400px] flex-col items-center justify-between gap-3 px-7 py-7 text-[13px] sm:flex-row min-[1600px]:px-10">
        <BrandMark size="sm">
          <span className="flex flex-col leading-none">
            <span className="text-muted font-medium">入微</span>
            <span className="text-faint mt-0.5 text-[9px] tracking-[0.2em]">RUWEI</span>
          </span>
        </BrandMark>
        <p>为电商运营与内容创作者打造的商品物料工作台</p>
        <p className="tabular-nums">© 2026 入微</p>
      </div>
    </footer>
  )
}
