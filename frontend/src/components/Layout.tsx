import { Link, NavLink, useNavigate } from 'react-router-dom'
import { BriefcaseIcon, LogOutIcon, UserIcon, KanbanIcon, CalendarIcon, ClipboardListIcon } from 'lucide-react'
import { useAuth } from '@/contexts/AuthContext'
import type { ReactNode } from 'react'

const NAV_LINKS = [
  { to: '/dashboard', label: 'Requisitions', icon: BriefcaseIcon },
  { to: '/pipeline',  label: 'Pipeline',     icon: KanbanIcon },
  { to: '/calendar',  label: 'Calendar',     icon: CalendarIcon },
  { to: '/audit-log', label: 'Audit Log',    icon: ClipboardListIcon },
]

// Shared layout for all authenticated recruiter pages.
// Renders the top nav + main content area.
export default function Layout({ children }: { children: ReactNode }) {
  const { recruiter, logout } = useAuth()
  const navigate = useNavigate()

  function handleLogout() {
    logout()
    navigate('/login')
  }

  return (
    <div className="min-h-screen flex flex-col bg-gray-50">
      {/* ── Top nav ─────────────────────────────────────────────────────── */}
      <header className="bg-white border-b border-gray-200 sticky top-0 z-10">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between">
          {/* Logo */}
          <Link to="/dashboard" className="flex items-center gap-2 font-bold text-brand-600 shrink-0">
            <div className="w-8 h-8 bg-brand-600 rounded-lg flex items-center justify-center">
              <BriefcaseIcon className="w-4 h-4 text-white" />
            </div>
            <span className="text-gray-900">ArshezAI</span>
          </Link>

          {/* Nav links */}
          <nav className="hidden sm:flex items-center gap-1 mx-6">
            {NAV_LINKS.map(({ to, label, icon: Icon }) => (
              <NavLink
                key={to}
                to={to}
                className={({ isActive }) =>
                  `flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-sm font-medium transition-colors ${
                    isActive
                      ? 'bg-brand-50 text-brand-600'
                      : 'text-gray-500 hover:text-gray-900 hover:bg-gray-100'
                  }`
                }
              >
                <Icon className="w-4 h-4" />
                {label}
              </NavLink>
            ))}
          </nav>

          {/* Right: recruiter name + logout */}
          <div className="flex items-center gap-4">
            <div className="flex items-center gap-2 text-sm text-gray-600">
              <UserIcon className="w-4 h-4" />
              <span className="hidden md:inline">{recruiter?.name}</span>
            </div>
            <button
              onClick={handleLogout}
              className="flex items-center gap-1 text-sm text-gray-500 hover:text-red-600 transition-colors"
            >
              <LogOutIcon className="w-4 h-4" />
              Logout
            </button>
          </div>
        </div>
      </header>

      {/* ── Page content ────────────────────────────────────────────────── */}
      <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-8">
        {children}
      </main>
    </div>
  )
}
