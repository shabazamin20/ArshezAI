import { createContext, useContext, useState, useCallback, type ReactNode } from 'react'
import { authApi } from '@/api/client'
import type { RecruiterResponse } from '@/types'

// ── Shape of what the context exposes to components ───────────────────────────
interface AuthContextType {
  recruiter: RecruiterResponse | null
  isAuthenticated: boolean
  login:    (email: string, password: string) => Promise<void>
  register: (name: string, email: string, password: string) => Promise<void>
  logout:   () => void
}

const AuthContext = createContext<AuthContextType | null>(null)

// ── Persisted state helpers ────────────────────────────────────────────────────
// We store the token and recruiter object in localStorage so the session
// survives a page refresh without needing to hit /api/auth/me again.
function loadStoredRecruiter(): RecruiterResponse | null {
  try {
    const raw = localStorage.getItem('arshezai_recruiter')
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

function persist(token: string, recruiter: RecruiterResponse) {
  localStorage.setItem('arshezai_token', token)
  localStorage.setItem('arshezai_recruiter', JSON.stringify(recruiter))
}

function clear() {
  localStorage.removeItem('arshezai_token')
  localStorage.removeItem('arshezai_recruiter')
}

// ── Provider ───────────────────────────────────────────────────────────────────
export function AuthProvider({ children }: { children: ReactNode }) {
  const [recruiter, setRecruiter] = useState<RecruiterResponse | null>(loadStoredRecruiter)

  const login = useCallback(async (email: string, password: string) => {
    const res = await authApi.login(email, password)
    const rec: RecruiterResponse = { id: res.recruiterId, email: res.email, name: res.name }
    persist(res.token, rec)
    setRecruiter(rec)
  }, [])

  const register = useCallback(async (name: string, email: string, password: string) => {
    const res = await authApi.register(name, email, password)
    const rec: RecruiterResponse = { id: res.recruiterId, email: res.email, name: res.name }
    persist(res.token, rec)
    setRecruiter(rec)
  }, [])

  const logout = useCallback(() => {
    clear()
    setRecruiter(null)
  }, [])

  return (
    <AuthContext.Provider value={{ recruiter, isAuthenticated: !!recruiter, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  )
}

// ── Hook ───────────────────────────────────────────────────────────────────────
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
