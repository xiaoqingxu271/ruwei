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
        <div className="flex flex-col items-center text-center">
          <BrandMark size="lg" />
          <p className="text-ink mt-4 text-[22px] font-semibold tracking-[0.12em]">入微</p>
          <p className="text-faint mt-1.5 text-[9px] tracking-[0.34em]">RUWEI</p>
          <p className="text-muted mt-3 text-xs tracking-[0.08em]">修到入微</p>

          <div className="mt-5 flex w-full items-center gap-3">
            <span aria-hidden className="bg-line h-px flex-1" />
            <h1 className="text-ink text-[30px] leading-none font-semibold tracking-[0.06em]">
              {copy.title}
            </h1>
            <span aria-hidden className="bg-line h-px flex-1" />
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

          {action.isError && (
            <p role="alert" className="text-danger text-sm">
              {errorMessage(action.error)}
            </p>
          )}

          <button
            type="submit"
            disabled={action.isPending}
            className="bg-primary rounded-control mt-2 w-full py-3.5 text-[15px] font-semibold text-[#0d0f11] transition-colors duration-150 hover:bg-white active:scale-[0.99] disabled:cursor-not-allowed disabled:opacity-50"
          >
            {action.isPending ? '处理中…' : copy.submit}
          </button>
        </form>

        <p className="text-muted mt-7 text-center text-sm">
          {copy.switchHint.split('？')[0]}？
          <button
            type="button"
            onClick={switchMode}
            className="text-ink hover:text-white ml-1 font-medium underline transition-colors"
          >
            {copy.switchHint.split('？')[1]}
          </button>
        </p>
      </div>
    </div>
  )
}

/** 登录页背景：只有一层很浅的中性明暗过渡，不做光晕与轨道装饰。 */
function AuthBackdrop() {
  return (
    <div
      aria-hidden
      className="pointer-events-none absolute inset-0 bg-[radial-gradient(70%_55%_at_50%_0%,rgb(255_255_255/0.05),transparent_72%)]"
    />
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
          className="border-line bg-soft text-ink placeholder:text-faint focus:border-line-strong rounded-control w-full border py-3.5 pr-11 pl-11 text-sm outline-none transition-colors focus:ring-1 focus:ring-white/20"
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
