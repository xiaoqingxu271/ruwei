import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'

import BrandMark from '@/components/BrandMark'
import ToastHost from '@/components/ToastHost'
import { useAuthActions, useCurrentUser } from '@/hooks/useAuth'

const NAV_ITEMS = [
  {
    to: '/create',
    label: '创作',
    icon: 'M5 5.5A2.5 2.5 0 0 1 7.5 3h9A2.5 2.5 0 0 1 19 5.5v13a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 5 18.5v-13ZM10 8.5v7l5-3.5-5-3.5Z',
  },
  { to: '/editor', label: '编辑', icon: 'M4 20h4L20 8l-4-4L4 16v4z' },
  { to: '/marketing', label: '导出', icon: 'M12 3v12m0 0-4-4m4 4 4-4M5 21h14' },
  {
    to: '/batch',
    label: '批量',
    icon: 'M12 3 3.5 7.5 12 12l8.5-4.5L12 3ZM3.5 12 12 16.5 20.5 12M3.5 16.5 12 21l8.5-4.5',
  },
]

function NavIcon({ path }: { path: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className="size-[22px] shrink-0" aria-hidden>
      <path d={path} stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  )
}

/** 工作台外壳：左侧常驻图标栏（图标 + 文字），对应原型里的 Pro 侧栏。 */
export default function WorkbenchLayout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { user } = useCurrentUser()
  const { logout } = useAuthActions()

  const signOut = () =>
    logout.mutate(undefined, { onSuccess: () => navigate('/', { replace: true }) })

  return (
    <div className="flex h-screen overflow-hidden">
      <nav
        className="border-line/70 relative z-30 flex w-16 shrink-0 flex-col items-center border-r bg-[#080b16]/85 py-5 backdrop-blur-xl min-[768px]:w-[86px]"
        aria-label="工作台"
      >
        <Link to="/" className="mb-7 flex flex-col items-center gap-1" aria-label="返回首页">
          <BrandMark size="md" />
          <span className="text-gradient hidden text-[13px] font-semibold tracking-[0.08em] min-[768px]:block">
            Pro
          </span>
        </Link>

        <ul className="flex w-full flex-1 flex-col items-center gap-1.5 px-2.5">
          {NAV_ITEMS.map((item) => {
            const active =
              pathname === item.to ||
              pathname.startsWith(`${item.to}/`) ||
              (item.to === '/editor' && pathname.startsWith('/candidates'))
            return (
              <li key={item.to} className="w-full">
                <NavLink
                  to={item.to}
                  title={item.label}
                  className={`relative flex w-full flex-col items-center gap-1 rounded-[14px] px-1 py-2.5 text-[13px] transition-colors duration-150 ${
                    active
                      ? 'bg-brand-soft text-brand-strong'
                      : 'text-faint hover:bg-soft hover:text-ink'
                  }`}
                >
                  {active && (
                    <span
                      aria-hidden
                      className="bg-primary absolute top-1/2 left-0 h-6 w-[3px] -translate-y-1/2 rounded-full"
                    />
                  )}
                  <NavIcon path={item.icon} />
                  <span className="hidden min-[768px]:block">{item.label}</span>
                </NavLink>
              </li>
            )
          })}
        </ul>

        <div className="border-line/70 mt-3 flex w-full flex-col items-center border-t px-2 pt-4">
          <button
            type="button"
            onClick={signOut}
            title={user ? `${user.username} · 退出登录` : '退出登录'}
            className="group flex w-full flex-col items-center gap-1.5 rounded-[14px] px-1 py-1.5 transition-colors hover:bg-soft"
          >
            <span className="relative">
              <span className="from-brand to-accent text-ink grid size-9 place-items-center rounded-full bg-linear-to-br text-sm font-semibold">
                {user?.username.slice(0, 1).toUpperCase() ?? '?'}
              </span>
              <span
                className="border-canvas bg-success absolute -right-0.5 -bottom-0.5 size-2.5 rounded-full border-2"
                aria-hidden
              />
            </span>
            <span className="text-faint group-hover:text-ink hidden text-[13px] min-[768px]:block">
              退出
            </span>
          </button>
        </div>
      </nav>

      <main className="bg-canvas min-w-0 flex-1 overflow-auto">
        <Outlet />
      </main>
      <ToastHost />
    </div>
  )
}
