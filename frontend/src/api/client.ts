import axios from 'axios'
import type {
  ApiResponse, AuthResponse, RecruiterResponse,
  Requisition, CreateRequisitionRequest, UpdateRequisitionRequest,
  CandidateResponse, SourcingStatusResponse, ValidateTokenResponse,
  VoiceStartResponse, VoiceTurnResponse,
  InterviewResponse, AuditLogPage, ConversationTranscriptResponse
} from '@/types'

// ── Axios instance ─────────────────────────────────────────────────────────────
// baseURL '/api' works in both environments:
//   • Dev: Vite proxy forwards /api/* → http://localhost:8080/api/*
//   • Prod: frontend is served by Spring Boot on the same origin
const api = axios.create({
  baseURL: '/api',
  headers: { 'Content-Type': 'application/json' },
})

// ── Request interceptor: attach JWT ───────────────────────────────────────────
api.interceptors.request.use(config => {
  const token = localStorage.getItem('arshezai_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

// ── Response interceptor: handle 401 ─────────────────────────────────────────
api.interceptors.response.use(
  res => res,
  err => {
    if (err.response?.status === 401) {
      localStorage.removeItem('arshezai_token')
      localStorage.removeItem('arshezai_recruiter')
      window.location.href = '/login'
    }
    return Promise.reject(err)
  }
)

// ── Unwrap helper: throws on ApiResponse.success = false ─────────────────────
function unwrap<T>(response: { data: ApiResponse<T> }): T {
  if (!response.data.success) throw new Error(response.data.error || 'API error')
  return response.data.data as T
}

// ── Auth ──────────────────────────────────────────────────────────────────────
export const authApi = {
  register: (name: string, email: string, password: string) =>
    api.post<ApiResponse<AuthResponse>>('/auth/register', { name, email, password }).then(unwrap),

  login: (email: string, password: string) =>
    api.post<ApiResponse<AuthResponse>>('/auth/login', { email, password }).then(unwrap),

  me: () =>
    api.get<ApiResponse<RecruiterResponse>>('/auth/me').then(unwrap),
}

// ── Requisitions ──────────────────────────────────────────────────────────────
export const requisitionsApi = {
  list: () =>
    api.get<ApiResponse<Requisition[]>>('/requisitions').then(unwrap),

  get: (id: number) =>
    api.get<ApiResponse<Requisition>>(`/requisitions/${id}`).then(unwrap),

  create: (data: CreateRequisitionRequest) =>
    api.post<ApiResponse<Requisition>>('/requisitions', data).then(unwrap),

  update: (id: number, data: UpdateRequisitionRequest) =>
    api.put<ApiResponse<Requisition>>(`/requisitions/${id}`, data).then(unwrap),

  delete: (id: number) =>
    api.delete<ApiResponse<void>>(`/requisitions/${id}`).then(unwrap),
}

// ── Sourcing & Candidates (Phase 4) ──────────────────────────────────────────
export const sourcingApi = {
  triggerSource: (requisitionId: number) =>
    api.post<ApiResponse<{ message: string; statusUrl: string }>>(`/requisitions/${requisitionId}/source`).then(unwrap),

  getStatus: (requisitionId: number) =>
    api.get<ApiResponse<SourcingStatusResponse>>(`/requisitions/${requisitionId}/sourcing-status`).then(unwrap),

  getCandidates: (requisitionId: number) =>
    api.get<ApiResponse<CandidateResponse[]>>(`/requisitions/${requisitionId}/candidates`).then(unwrap),

  gradeAll: (requisitionId: number) =>
    api.post<ApiResponse<{ graded: number; failed: number }>>(`/requisitions/${requisitionId}/grade-all`).then(unwrap),

  updateCandidateStatus: (requisitionId: number, candidateId: number, status: string) =>
    api.patch<ApiResponse<CandidateResponse>>(
      `/requisitions/${requisitionId}/candidates/${candidateId}/status`,
      { status }
    ).then(unwrap),
}

// ── Outreach (Phase 5) ────────────────────────────────────────────────────────
export const outreachApi = {
  sendOne: (candidateId: number) =>
    api.post<ApiResponse<{ message: string }>>(`/candidates/${candidateId}/send-outreach`).then(unwrap),

  sendAllApproved: (requisitionId: number) =>
    api.post<ApiResponse<{ sent: number; skipped: number; failed: number }>>(
      `/requisitions/${requisitionId}/send-all-approved`
    ).then(unwrap),

  validateToken: (token: string) =>
    api.get<ApiResponse<ValidateTokenResponse>>(`/public/interview/validate/${token}`).then(unwrap),
}

// ── Voice interview (Phase 6) ─────────────────────────────────────────────────
export const voiceApi = {
  /** Start a new voice conversation — returns conversationId + opening greeting. */
  start: (token: string, lang = 'en') =>
    api.post<ApiResponse<VoiceStartResponse>>(`/public/voice/start/${token}?lang=${lang}`).then(unwrap),

  /** Send one user utterance — returns Claude's reply + conversation state. */
  turn: (conversationId: number, userText: string, lang = 'en') =>
    api.post<ApiResponse<VoiceTurnResponse>>('/public/voice/turn', { conversationId, userText, lang }).then(unwrap),

  /** Start a rescheduling conversation after cancelling the existing interview. */
  startReschedule: (token: string, lang = 'en') =>
    api.post<ApiResponse<VoiceStartResponse>>(`/public/reschedule/start/${token}?lang=${lang}`).then(unwrap),
}

// ── Google Calendar ───────────────────────────────────────────────────────────
export const googleApi = {
  getConnectUrl: () =>
    api.get<ApiResponse<{ authUrl: string }>>('/auth/google/connect-url').then(unwrap),

  getStatus: () =>
    api.get<ApiResponse<{ connected: boolean }>>('/auth/google/status').then(unwrap),
}

// ── Phase 7: Dashboard / Pipeline / Calendar / Audit ─────────────────────────
export const dashboardApi = {
  /** All candidates grouped by status — for Kanban pipeline view. */
  getPipeline: () =>
    api.get<ApiResponse<Record<string, CandidateResponse[]>>>('/dashboard/pipeline').then(unwrap),

  /** Upcoming CONFIRMED interviews — for calendar view. */
  getInterviews: () =>
    api.get<ApiResponse<InterviewResponse[]>>('/dashboard/interviews').then(unwrap),

  /** Paginated, filterable audit log. */
  getAuditLog: (params: { page?: number; size?: number; entityType?: string; action?: string }) =>
    api.get<ApiResponse<AuditLogPage>>('/audit-log', { params }).then(unwrap),

  /** Full voice conversation transcript for a candidate. */
  getConversationTranscript: (candidateId: number) =>
    api.get<ApiResponse<ConversationTranscriptResponse>>(`/candidates/${candidateId}/conversation`).then(unwrap),
}
