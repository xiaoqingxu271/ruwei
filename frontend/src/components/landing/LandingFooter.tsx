import BrandMark from '@/components/BrandMark'

export default function LandingFooter() {
  return (
    <footer className="border-line/70 border-t">
      <div className="text-faint mx-auto flex max-w-[1400px] flex-col items-center justify-between gap-3 px-7 py-7 text-[13px] sm:flex-row min-[1600px]:px-10">
        <BrandMark size="sm">
          <span className="text-muted font-medium">AI 修图智能体</span>
        </BrandMark>
        <p>为电商运营与内容创作者打造的商品物料工作台</p>
        <p className="tabular-nums">© 2026 AI 修图智能体</p>
      </div>
    </footer>
  )
}
