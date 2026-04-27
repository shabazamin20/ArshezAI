// ── API envelope (matches Java ApiResponse<T>) ───────────────────────────────
export interface ApiResponse<T> {
  success: boolean
  data?: T
  error?: string
}

// ── Auth ─────────────────────────────────────────────────────────────────────
export interface AuthResponse {
  token: string
  recruiterId: number
  email: string
  name: string
}

export interface RecruiterResponse {
  id: number
  email: string
  name: string
}

// ── Requisitions ─────────────────────────────────────────────────────────────
export type RequisitionStatus = 'DRAFT' | 'ACTIVE' | 'CLOSED'
export type WorkMode = 'REMOTE' | 'HYBRID' | 'ONSITE'

export interface Requisition {
  id: number
  title: string
  description: string
  skills: string[]
  minExperienceYears: number | null
  location: string | null
  workMode: WorkMode | null
  status: RequisitionStatus
  createdAt: string
  updatedAt: string
}

export interface CreateRequisitionRequest {
  title: string
  description: string
  skills: string[]
  minExperienceYears: number | null
  location: string | null
  workMode: WorkMode | null
}

export interface UpdateRequisitionRequest {
  title?: string
  description?: string
  skills?: string[]
  minExperienceYears?: number | null
  location?: string | null
  workMode?: WorkMode | null
  status?: RequisitionStatus
}

// ── Candidates (Phase 4) ──────────────────────────────────────────────────────
export type CandidateStatus =
  | 'SOURCED' | 'APPROVED' | 'CONTACTED' | 'SCHEDULED' | 'REJECTED' | 'DECLINED'

export interface Candidate {
  id: number
  requisitionId: number
  name: string
  email: string | null
  phone: string | null
  profileUrl: string | null
  source: string | null
  rawProfileJson: string | null
  gradeScore: number | null
  gradeReasoning: string | null
  status: CandidateStatus
  createdAt: string
  updatedAt: string
}

// ── Sourcing (Phase 4) ────────────────────────────────────────────────────────
export interface SourcingStatusResponse {
  requisitionId: number
  totalCandidates: number
  sourced: number
  approved: number
  contacted: number
  scheduled: number
  rejected: number
  declined: number
  gradingAvailable: boolean
}

export interface CandidateResponse {
  id: number
  requisitionId: number
  name: string
  email: string | null
  phone: string | null
  profileUrl: string | null
  source: string | null
  gradeScore: number | null
  gradeReasoning: string | null
  status: CandidateStatus
  createdAt: string
  updatedAt: string
}

// ── Outreach (Phase 5) ────────────────────────────────────────────────────────
export interface ValidateTokenResponse {
  valid: boolean
  reason: string
  candidateName: string | null
  jobTitle: string | null
  candidateId: number | null
  requisitionId: number | null
}

// ── Voice interview (Phase 6) ─────────────────────────────────────────────────
export interface VoiceStartResponse {
  conversationId: number
  replyText: string
}

export interface SlotOption {
  label: string      // "Thursday, May 8 at 10:00 AM IST"
  slotStart: string  // ISO-8601 with offset
  slotEnd: string    // ISO-8601 with offset
}

export interface VoiceTurnResponse {
  replyText: string
  conversationEnded: boolean
  endReason: string | null
  meetingLink: string | null
  scheduledAt: string | null
  slots: SlotOption[] | null
}

// ── Phase 7: Dashboard / Pipeline / Calendar / Audit ─────────────────────────

export interface InterviewResponse {
  id: number
  candidateName: string
  candidateEmail: string | null
  requisitionTitle: string
  slotStart: string
  slotEnd: string
  meetingLink: string | null
  status: string
}

export interface AuditLogEntry {
  id: number
  entityType: string
  entityId: string
  action: string
  actor: string | null
  detailsJson: string | null
  createdAt: string
}

export interface AuditLogPage {
  content: AuditLogEntry[]
  totalElements: number
  totalPages: number
  page: number
  size: number
}

export interface ConversationTurnEntry {
  role: 'USER' | 'ASSISTANT' | 'TOOL'
  content: string
  toolCallsJson: string | null
  turnIndex: number
  createdAt: string
}

export interface ConversationTranscriptResponse {
  conversationId: number
  startedAt: string
  endedAt: string | null
  outcome: string
  turns: ConversationTurnEntry[]
}
