import { useState } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom'

import BrandMark from '@/components/BrandMark'
import { errorMessage, useAuthActions, useCurrentUser } from '@/hooks/useAuth'

type Mode = 'login' | 'register'
type Rules = { minLength?: number; maxLength?: number; pattern?: string; title?: string }

const COPY: Record<Mode, { title: string; submit: string; switchTo: Mode; switchHint: string }> = {
  login: { title: '登录', submit: '登录', switchTo: 'register', switchHint: '还没有账号？注册' },
  register: {
    title: '创建账号',
    submit: '注册并进入',
    switchTo: 'login',
    switchHint: '已有账号？登录',
  },
}

// 与后端 Credentials 一致，注册时先在浏览器拦下，不用等一次请求。登录不限长度，老账号也进得来。
const RULES: Record<Mode, { username: Rules; password: Rules }> = {
  login: { username: {}, password: {} },
  register: {
    username: {
      minLength: 3,
      maxLength: 32,
      pattern: '[\\p{L}\\p{N}_]{3,32}',
      title: '3–32 位字母、数字或下划线',
    },
    password: { minLength: 6, maxLength: 64, title: '6–64 位' },
  },
}

export default function AuthPage() {
  const [params, setParams] = useSearchParams()
  const mode: Mode = params.get('mode') === 'register' ? 'register' : 'login'
  const copy = COPY[mode]

  const navigate = useNavigate()
  const { user, isLoading } = useCurrentUser()
  const { login, register } = useAuthActions()
  const action = mode === 'login' ? login : register

  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')

  if (!isLoading && user) return <Navigate to="/create" replace />

  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    action.mutate({ username, password }, { onSuccess: () => navigate('/create', { replace: true }) })
  }

  const switchMode = () => {
    action.reset()
    setParams({ mode: copy.switchTo })
  }

  return (
    <div className="relative isolate flex min-h-screen items-center justify-center overflow-hidden px-6 py-16">
      <AuthBackdrop />

      <Link
        to="/"
        className="text-muted hover:text-ink absolute top-6 left-8 z-10 inline-flex items-center gap-2 text-sm transition-colors"
      >
        <span aria-hidden>←</span> 返回首页
      </Link>

      <div className="glass-strong shadow-panel relative z-10 w-full max-w-[500px] rounded-[28px] px-10 py-11 sm:px-12">
        <div
          aria-hidden
          className="pointer-events-none absolute inset-x-10 -top-px h-px bg-linear-to-r from-transparent via-white/50 to-transparent"
        />

        <div className="flex flex-col items-center text-center">
          <BrandMark size="lg" />
          <p className="text-gradient mt-4 text-[22px] font-semibold tracking-wide">
            AI 修图智能体
          </p>

          <div className="mt-5 flex w-full items-center gap-3">
            <span aria-hidden className="h-px flex-1 bg-linear-to-r from-transparent to-white/25" />
            <h1 className="text-ink text-[30px] leading-none font-semibold tracking-[0.06em]">
              {copy.title}
            </h1>
            <span aria-hidden className="h-px flex-1 bg-linear-to-l from-transparent to-white/25" />
          </div>
        </div>

        <form onSubmit={submit} className="mt-9 space-y-5">
          <Field
            label="用户名"
            value={username}
            onChange={setUsername}
            autoComplete="username"
            placeholder="3–32 位字母、数字或下划线"
            rules={RULES[mode].username}
            icon={
              <svg viewBox="0 0 24 24" fill="none" className="size-[18px]" aria-hidden>
                <circle cx="12" cy="8" r="3.6" stroke="currentColor" strokeWidth="1.7" />
                <path
                  d="M4.8 20c.7-3.4 3.6-5.4 7.2-5.4s6.5 2 7.2 5.4"
                  stroke="currentColor"
                  strokeWidth="1.7"
                  strokeLinecap="round"
                />
              </svg>
            }
          />
          <Field
            label="密码"
            type="password"
            value={password}
            onChange={setPassword}
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            placeholder="至少 6 位"
            rules={RULES[mode].password}
            icon={
              <svg viewBox="0 0 24 24" fill="none" className="size-[18px]" aria-hidden>
                <rect x="5" y="10.5" width="14" height="9.5" rx="2.6" stroke="currentColor" strokeWidth="1.7" />
                <path
                  d="M8.4 10.5V7.8a3.6 3.6 0 0 1 7.2 0v2.7"
                  stroke="currentColor"
                  strokeWidth="1.7"
                  strokeLinecap="round"
                />
              </svg>
            }
          />

          {action.isError && <p className="text-danger text-sm">{errorMessage(action.error)}</p>}

          <button
            type="submit"
            disabled={action.isPending}
            className="bg-primary glow-primary rounded-control text-ink focus-visible:outline-brand mt-2 w-full py-3.5 text-[15px] font-semibold transition-all duration-150 hover:brightness-110 active:scale-[0.99] disabled:cursor-not-allowed disabled:opacity-50"
          >
            {action.isPending ? '处理中…' : copy.submit}
          </button>
        </form>

        <p className="text-muted mt-7 text-center text-sm">
          {copy.switchHint.split('？')[0]}？
          <button
            type="button"
            onClick={switchMode}
            className="text-brand-strong hover:text-ink ml-1 font-medium transition-colors"
          >
            {copy.switchHint.split('？')[1]}
          </button>
        </p>
      </div>
    </div>
  )
}

/** 登录页背景：深空光晕 + 细网格 + 两条轨道弧线，纯 CSS，不依赖图片。 */
function AuthBackdrop() {
  return (
    <div className="pointer-events-none absolute inset-0 overflow-hidden" aria-hidden>
      <div className="bg-grid absolute inset-x-0 top-0 h-full opacity-60" />
      <div className="absolute -top-40 left-1/2 h-[520px] w-[820px] -translate-x-1/2 rounded-full bg-[radial-gradient(closest-side,rgb(79_123_255/0.35),transparent)] blur-2xl" />
      <div className="absolute -right-24 bottom-0 h-[420px] w-[520px] rounded-full bg-[radial-gradient(closest-side,rgb(168_85_247/0.28),transparent)] blur-2xl" />
      <div className="absolute -bottom-32 -left-24 h-[420px] w-[520px] rounded-full bg-[radial-gradient(closest-side,rgb(34_211_238/0.14),transparent)] blur-2xl" />
      <div className="border-brand/25 absolute top-1/2 left-1/2 h-[720px] w-[1180px] -translate-x-1/2 -translate-y-1/2 rotate-[-14deg] rounded-[50%] border" />
      <div className="border-accent/20 absolute top-1/2 left-1/2 h-[880px] w-[1420px] -translate-x-1/2 -translate-y-1/2 rotate-[10deg] rounded-[50%] border" />
      <span className="bg-brand absolute top-[26%] left-[16%] size-1.5 rounded-full shadow-[0_0_12px_3px_rgb(91_124_250/0.8)]" />
      <span className="bg-accent absolute top-[18%] right-[22%] size-1 rounded-full shadow-[0_0_10px_3px_rgb(164_139_255/0.7)]" />
      <span className="bg-white/70 absolute bottom-[26%] left-[26%] size-1 rounded-full" />
    </div>
  )
}

function Field({
  label,
  value,
  onChange,
  type = 'text',
  autoComplete,
  placeholder,
  rules,
  icon,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  type?: string
  autoComplete?: string
  placeholder?: string
  rules?: Rules
  icon?: React.ReactNode
}) {
  const [reveal, setReveal] = useState(false)
  const password = type === 'password'

  return (
    <label className="block">
      <span className="text-muted mb-2 block text-sm">{label}</span>
      <span className="relative block">
        <span className="text-faint pointer-events-none absolute top-1/2 left-3.5 -translate-y-1/2">
          {icon}
        </span>
        <input
          type={password && reveal ? 'text' : type}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          autoComplete={autoComplete}
          placeholder={placeholder}
          required
          {...rules}
          className="border-line bg-soft text-ink placeholder:text-faint focus:border-brand/70 focus:ring-brand/25 rounded-control w-full border py-3.5 pr-11 pl-11 text-sm outline-none transition-colors focus:ring-2"
        />
        {password && (
          <button
            type="button"
            onClick={() => setReveal((open) => !open)}
            title={reveal ? '隐藏密码' : '显示密码'}
            aria-label={reveal ? '隐藏密码' : '显示密码'}
            className="text-faint hover:text-ink absolute top-1/2 right-3 -translate-y-1/2 p-1 transition-colors"
          >
            <svg viewBox="0 0 24 24" fill="none" className="size-[18px]" aria-hidden>
              <path
                d="M2.8 12S6.2 6.2 12 6.2 21.2 12 21.2 12 17.8 17.8 12 17.8 2.8 12 2.8 12Z"
                stroke="currentColor"
                strokeWidth="1.7"
              />
              <circle cx="12" cy="12" r="2.6" stroke="currentColor" strokeWidth="1.7" />
            </svg>
          </button>
        )}
      </span>
    </label>
  )
}
