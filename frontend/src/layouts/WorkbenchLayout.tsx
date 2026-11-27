import { useEffect, useState } from 'react'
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
  const [menuOpen, setMenuOpen] = useState(false)

  useEffect(() => {
    if (!menuOpen) return
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMenuOpen(false)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [menuOpen])

  const signOut = () => {
    setMenuOpen(false)
    logout.mutate(undefined, { onSuccess: () => navigate('/', { replace: true }) })
  }

  return (
    <div className="flex h-screen overflow-hidden">
      <a
        href="#main-content"
        className="focus:bg-primary sr-only focus:not-sr-only focus:fixed focus:top-4 focus:left-4 focus:z-50 focus:rounded-[10px] focus:px-4 focus:py-2 focus:text-sm focus:font-semibold focus:text-[#0d0f11]"
      >
        跳到主要内容
      </a>

      <nav
        className="border-line/70 relative z-30 flex w-16 shrink-0 flex-col items-center border-r bg-[#111315] py-5 min-[768px]:w-[76px]"
        aria-label="工作台"
      >
        <Link to="/" className="mb-7 flex flex-col items-center gap-1" aria-label="返回首页">
          <BrandMark size="md" />
        </Link>

        <ul className="flex w-full flex-1 flex-col items-center gap-1.5 px-2.5">
          {NAV_ITEMS.map((item) => {
            const active =
              pathname === item.to ||
              pathname.startsWith(`${item.to}/`) ||
              (item.to === '/create' && pathname.startsWith('/candidates'))
            return (
              <li key={item.to} className="w-full">
                <NavLink
                  to={item.to}
                  title={item.label}
                  aria-label={item.label}
                  className={`group relative flex w-full items-center justify-center rounded-[14px] p-3 text-[13px] transition-colors duration-150 ${
                    active
                      ? 'bg-soft text-ink'
                      : 'text-faint hover:bg-soft hover:text-ink'
                  }`}
                >
                  {active && (
                    <span
                      aria-hidden
                      className="absolute top-1/2 -left-2.5 h-6 w-[3px] -translate-y-1/2 rounded-full bg-white/70"
                    />
                  )}
                  <NavIcon path={item.icon} />
                  <span
                    aria-hidden
                    className="border-line bg-paper text-ink shadow-control pointer-events-none absolute left-[calc(100%+10px)] z-40 hidden rounded-[8px] border px-2.5 py-1 text-[13px] whitespace-nowrap group-hover:block group-focus-visible:block"
                  >
                    {item.label}
                  </span>
                </NavLink>
              </li>
            )
          })}
        </ul>

        <div className="border-line/70 relative mt-3 flex w-full flex-col items-center border-t px-2 pt-4">
          {menuOpen && (
            <>
              <button
                type="button"
                aria-label="关闭用户菜单"
                tabIndex={-1}
                onClick={() => setMenuOpen(false)}
                className="fixed inset-0 z-40 cursor-default"
              />
              <div
                role="menu"
                aria-label="用户菜单"
                className="border-line bg-paper shadow-panel absolute bottom-2 left-full z-50 ml-2 w-52 rounded-[12px] border p-1.5 text-left"
              >
                <p className="text-faint truncate px-2.5 py-2 text-xs">{user?.username}</p>
                <button
                  type="button"
                  role="menuitem"
                  onClick={signOut}
                  className="text-ink hover:bg-soft flex w-full items-center gap-2 rounded-[8px] px-2.5 py-2 text-left text-[13px] transition-colors"
                >
                  退出登录
                </button>
              </div>
            </>
          )}
          <button
            type="button"
            onClick={() => setMenuOpen((open) => !open)}
            aria-haspopup="menu"
            aria-expanded={menuOpen}
            title={user ? `${user.username} · 账号` : '账号'}
            className="group flex w-full items-center justify-center rounded-[14px] p-1.5 transition-colors hover:bg-soft"
          >
            <span className="relative">
              <span className="text-ink grid size-9 place-items-center rounded-full border border-white/12 bg-[#232629] text-sm font-semibold">
                {user?.username.slice(0, 1).toUpperCase() ?? '?'}
              </span>
              <span
                className="border-canvas bg-success absolute -right-0.5 -bottom-0.5 size-2.5 rounded-full border-2"
                aria-hidden
              />
            </span>
          </button>
        </div>
      </nav>

      <main id="main-content" className="bg-canvas min-w-0 flex-1 overflow-auto">
        <Outlet />
      </main>
      <ToastHost />
    </div>
  )
}
