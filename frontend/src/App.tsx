import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import { useAuth } from '@/contexts/AuthContext'
import Login from '@/pages/Login'
import Register from '@/pages/Register'
import Dashboard from '@/pages/Dashboard'
import RequisitionForm from '@/pages/RequisitionForm'
import RequisitionDetail from '@/pages/RequisitionDetail'
import VoiceInterview from '@/pages/VoiceInterview'
import Pipeline from '@/pages/Pipeline'
import Calendar from '@/pages/Calendar'
import AuditLog from '@/pages/AuditLog'
import type { ReactNode } from 'react'

function ProtectedRoute({ children }: { children: ReactNode }) {
  const { recruiter } = useAuth()
  return recruiter ? <>{children}</> : <Navigate to="/login" replace />
}

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/login"    element={<Login />} />
        <Route path="/register" element={<Register />} />

        {/* Candidate-facing voice page — no auth required */}
        <Route path="/interview/:token" element={<VoiceInterview />} />

        <Route path="/dashboard"            element={<ProtectedRoute><Dashboard /></ProtectedRoute>} />
        <Route path="/pipeline"             element={<ProtectedRoute><Pipeline /></ProtectedRoute>} />
        <Route path="/calendar"             element={<ProtectedRoute><Calendar /></ProtectedRoute>} />
        <Route path="/audit-log"            element={<ProtectedRoute><AuditLog /></ProtectedRoute>} />
        <Route path="/requisitions/new"     element={<ProtectedRoute><RequisitionForm /></ProtectedRoute>} />
        <Route path="/requisitions/:id/edit" element={<ProtectedRoute><RequisitionForm /></ProtectedRoute>} />
        <Route path="/requisitions/:id"     element={<ProtectedRoute><RequisitionDetail /></ProtectedRoute>} />

        <Route path="/" element={<Navigate to="/dashboard" replace />} />
        <Route path="*" element={<Navigate to="/dashboard" replace />} />
      </Routes>
    </BrowserRouter>
  )
}
