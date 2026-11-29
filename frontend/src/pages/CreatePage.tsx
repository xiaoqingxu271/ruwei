import { Images, Sparkles, Upload } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'

import AssetLibrary from '@/components/AssetLibrary'
import GenerateForm from '@/components/GenerateForm'
import ImageDropzone from '@/components/ImageDropzone'
import { errorMessage } from '@/hooks/useAuth'
import { useAssetLibrary, useUploadAsset } from '@/hooks/useAssets'
import { useGenerate } from '@/hooks/useRun'
import { useCreateSession } from '@/hooks/useSessions'
import { readPromptDraft, savePromptDraft } from '@/lib/promptDraft'
import { SHOWCASE_CASES } from '@/lib/showcase'

type CreateMode = 'generate' | 'upload'

export default function CreatePage() {
  const navigate = useNavigate()
  const { data: groups = [], isPending } = useAssetLibrary()
  const upload = useUploadAsset()
  const generate = useGenerate()
  const createSession = useCreateSession()
  const [mode, setMode] = useState<CreateMode>('generate')
  const [draft, setDraft] = useState(readPromptDraft())
  const [activeTemplate, setActiveTemplate] = useState<string | null>(null)
  const [templateKey, setTemplateKey] = useState(0)

  const openEditor = (assetId: string) =>
    createSession.mutate(
      { current_asset_id: assetId },
      { onSuccess: (session) => navigate(`/editor/${session.id}`) },
    )

  const applyTemplate = (id: string, prompt: string) => {
    setActiveTemplate(id)
    setTemplateKey((key) => key + 1)
    setDraft(prompt)
    setMode('generate')
    document.getElementById('create-composer')?.scrollIntoView({ block: 'center' })
  }

  return (
    <div className="mx-auto max-w-[1320px] px-5 py-10 sm:px-8 lg:py-12">
      <section className="text-center">
        <h1 className="text-ink text-[36px] leading-tight font-semibold tracking-[-0.035em] text-balance sm:text-[48px]">
          今天想做什么图？
        </h1>
        <p className="text-muted mx-auto mt-3 max-w-xl text-[15px] leading-relaxed">
          描述一个画面，或上传商品图继续精修。
        </p>

        <div className="mt-7 inline-flex rounded-[12px] border border-line bg-paper p-1" role="tablist" aria-label="创作方式">
          {[
            { id: 'generate' as const, label: '文字生成', icon: Sparkles },
            { id: 'upload' as const, label: '上传精修', icon: Upload },
          ].map((item) => (
            <button
              key={item.id}
              type="button"
              role="tab"
              aria-selected={mode === item.id}
              aria-controls="create-composer"
              onClick={() => setMode(item.id)}
              className={`flex items-center gap-2 rounded-[9px] px-5 py-2.5 text-[14px] font-medium transition-colors ${
                mode === item.id ? 'bg-primary text-[#15180f]' : 'text-muted hover:text-ink'
              }`}
            >
              <item.icon className="size-4" strokeWidth={1.8} />
              {item.label}
            </button>
          ))}
        </div>

        <div id="create-composer" role="tabpanel" className="mx-auto mt-6 max-w-[980px] scroll-mt-6 text-left">
          {mode === 'generate' ? (
            <GenerateForm
              key={templateKey}
              defaultPrompt={draft}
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
          ) : (
            <div className="rounded-[20px] border border-line bg-paper p-4 sm:p-6">
              <ImageDropzone
                onFile={(file) => upload.mutate(file, { onSuccess: (asset) => openEditor(asset.id) })}
                disabled={upload.isPending || createSession.isPending}
                hint="JPG / PNG / WebP，单张不超过 20 MB，上传后直接进入编辑器"
              />
            </div>
          )}
          {mode === 'generate' && generate.isError && (
            <p className="text-danger mt-3 text-sm" role="alert">{errorMessage(generate.error)}</p>
          )}
          {mode === 'upload' && upload.isError && (
            <p className="text-danger mt-3 text-sm" role="alert">{errorMessage(upload.error)}</p>
          )}
        </div>
      </section>

      <section className="mt-14">
        <div>
          <h2 className="text-ink text-[22px] font-semibold tracking-[-0.02em]">从一个方向开始</h2>
          <p className="text-muted mt-1.5 text-[14px]">选择模板会填入完整提示词，你可以继续修改。</p>
        </div>
        <div className="mt-5 grid grid-cols-2 gap-4 lg:grid-cols-4">
          {SHOWCASE_CASES.slice(0, 4).map((item) => (
            <button
              key={item.id}
              type="button"
              aria-pressed={activeTemplate === item.id}
              onClick={() => applyTemplate(item.id, item.prompt)}
              className={`group min-w-0 text-left ${activeTemplate === item.id ? 'text-ink' : ''}`}
            >
              <span className={`block overflow-hidden rounded-[14px] border bg-paper transition-colors ${
                activeTemplate === item.id ? 'border-brand' : 'border-white/10 group-hover:border-white/25'
              }`}>
                <img
                  src={item.image}
                  alt={`${item.title}模板封面`}
                  width={1200}
                  height={900}
                  loading="lazy"
                  className="aspect-[4/3] w-full object-cover transition-transform duration-300 group-hover:scale-[1.025]"
                />
              </span>
              <span className="text-ink mt-3 block truncate text-[15px] font-medium">{item.title}</span>
              <span className="text-faint mt-0.5 block text-[13px]">{item.category}</span>
            </button>
          ))}
        </div>
        <p className="text-faint mt-4 text-[12px]">模板封面为 AI 生成演示图。</p>
      </section>

      <section className="border-line mt-16 border-t pt-8">
        <div className="mb-5 flex items-end justify-between gap-4">
          <div>
            <h2 className="text-ink text-[22px] font-semibold tracking-[-0.02em]">历史素材</h2>
            <p className="text-muted mt-1.5 text-[14px]">继续编辑，或把已有素材导出为投放物料。</p>
          </div>
        </div>

        {isPending ? (
          <div className="grid gap-4 md:grid-cols-2 min-[1500px]:grid-cols-3" aria-label="正在加载历史素材">
            {[0, 1, 2].map((item) => (
              <div key={item} className="border-line h-[136px] animate-pulse rounded-[16px] border bg-paper" />
            ))}
          </div>
        ) : groups.length === 0 ? (
          <div className="border-line flex flex-col items-center rounded-[16px] border border-dashed px-6 py-12 text-center">
            <Images className="text-faint size-7" strokeWidth={1.5} />
            <h3 className="text-ink mt-4 text-[16px] font-medium">还没有素材</h3>
            <p className="text-muted mt-1.5 max-w-sm text-[14px] leading-relaxed">
              从上方模板生成第一张图，或切换到上传精修。
            </p>
          </div>
        ) : (
          <AssetLibrary
            groups={groups}
            onOpenSession={(sessionId) => navigate(`/editor/${sessionId}`)}
            onOpenAsset={openEditor}
          />
        )}
      </section>
    </div>
  )
}
