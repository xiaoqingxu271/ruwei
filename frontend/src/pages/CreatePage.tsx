import { useNavigate } from 'react-router-dom'

import AssetLibrary from '@/components/AssetLibrary'
import GenerateForm from '@/components/GenerateForm'
import ImageDropzone from '@/components/ImageDropzone'
import PageHeader from '@/components/ui/PageHeader'
import { errorMessage } from '@/hooks/useAuth'
import { useAssetLibrary, useUploadAsset } from '@/hooks/useAssets'
import { useGenerate } from '@/hooks/useRun'
import { useCreateSession } from '@/hooks/useSessions'
import { readPromptDraft, savePromptDraft } from '@/lib/promptDraft'

export default function CreatePage() {
  const navigate = useNavigate()
  const { data: groups = [], isPending } = useAssetLibrary()
  const upload = useUploadAsset()
  const generate = useGenerate()
  const createSession = useCreateSession()

  const openEditor = (assetId: string) =>
    createSession.mutate(
      { current_asset_id: assetId },
      { onSuccess: (session) => navigate(`/editor/${session.id}`) },
    )

  return (
    <div className="mx-auto max-w-[1240px] px-7 py-8 min-[1600px]:px-10 min-[1600px]:py-10">
      <PageHeader title="创作" subtitle="用文字创造精彩的视觉内容" />

      <GenerateForm
        defaultPrompt={readPromptDraft()}
        pending={generate.isPending}
        onSubmit={(input) =>
          generate.mutate(input, {
            onSuccess: (run) => {
              savePromptDraft('')
              navigate(`/candidates/${run.id}`)
            },
          })
        }
      />
      {generate.isError && (
        <p className="text-danger mt-2 text-sm">{errorMessage(generate.error)}</p>
      )}

      <section className="mt-9">
        <SectionHead title="上传已有图片" hint="支持多种格式，快速生成高质量图片" />
        <ImageDropzone
          onFile={(file) => upload.mutate(file, { onSuccess: (asset) => openEditor(asset.id) })}
          disabled={upload.isPending || createSession.isPending}
        />
        {upload.isError && (
          <p className="text-danger mt-2 text-sm">{errorMessage(upload.error)}</p>
        )}
      </section>

      <section className="mt-9">
        <SectionHead title="历史素材" hint="查看和管理你的创作历史" />

        {isPending ? (
          <p className="text-faint text-sm">加载中…</p>
        ) : groups.length === 0 ? (
          <p className="text-faint text-sm">还没有素材，先描述画面或上传一张图片。</p>
        ) : (
          <AssetLibrary
            groups={groups}
            onOpenSession={(sessionId) => navigate(`/editor/${sessionId}`)}
            onOpenAsset={openEditor}
          />
        )}
      </section>

      <div className="glass mt-10 flex flex-wrap items-center justify-between gap-4 rounded-[18px] px-7 py-6">
        <p className="text-gradient text-[22px] leading-snug font-semibold italic">
          <span className="block">每一个想法，</span>
          <span className="block">都值得被看见。</span>
        </p>
        <p className="text-faint text-sm">Pro 创作 · 让想象力更自由 ✦</p>
      </div>
    </div>
  )
}

function SectionHead({ title, hint }: { title: string; hint: string }) {
  return (
    <div className="mb-3 flex flex-wrap items-baseline gap-x-3 gap-y-1">
      <h2 className="text-ink text-lg font-semibold">{title}</h2>
      <p className="text-faint text-[13px]">{hint}</p>
    </div>
  )
}
