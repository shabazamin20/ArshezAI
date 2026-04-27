import { useState } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import {
  ArrowLeftIcon, Loader2Icon, PlayIcon, StarIcon,
  CheckIcon, XIcon, ExternalLinkIcon, ChevronDownIcon, ChevronUpIcon,
  MailIcon
} from 'lucide-react'
import Layout from '@/components/Layout'
import { requisitionsApi, sourcingApi, outreachApi } from '@/api/client'
import type { CandidateResponse } from '@/types'

// ── Grade badge ────────────────────────────────────────────────────────────────
function GradeBadge({ score }: { score: number | null }) {
  if (score === null) return <span className="text-xs text-gray-400">—</span>
  const color =
    score >= 80 ? 'bg-green-100 text-green-700' :
    score >= 60 ? 'bg-yellow-100 text-yellow-700' :
    score >= 40 ? 'bg-orange-100 text-orange-700' :
                  'bg-red-100 text-red-600'
  return (
    <span className={`inline-flex px-2 py-0.5 rounded-full text-xs font-semibold ${color}`}>
      {score}
    </span>
  )
}

// ── Status badge ───────────────────────────────────────────────────────────────
function StatusBadge({ status }: { status: string }) {
  const styles: Record<string, string> = {
    SOURCED:   'bg-blue-50 text-blue-700',
    APPROVED:  'bg-green-100 text-green-700',
    CONTACTED: 'bg-purple-100 text-purple-700',
    SCHEDULED: 'bg-teal-100 text-teal-700',
    REJECTED:  'bg-red-100 text-red-600',
    DECLINED:  'bg-gray-100 text-gray-600',
  }
  return (
    <span className={`inline-flex px-2 py-0.5 rounded-full text-xs font-medium ${styles[status] ?? 'bg-gray-100 text-gray-600'}`}>
      {status}
    </span>
  )
}

// ── Candidate drawer ───────────────────────────────────────────────────────────
function CandidateDrawer({
  candidate,
  onClose,
  onApprove,
  onReject,
  isPending,
}: {
  candidate: CandidateResponse
  onClose: () => void
  onApprove: () => void
  onReject: () => void
  isPending: boolean
}) {
  // Parse grading JSON if available
  let gradeData: { score?: number; strengths?: string[]; concerns?: string[]; recommendation?: string } | null = null
  if (candidate.gradeReasoning && !candidate.gradeReasoning.startsWith('PARSE_ERROR')) {
    try { gradeData = JSON.parse(candidate.gradeReasoning) } catch { /* raw text */ }
  }

  // Parse raw profile summary
  let summary = ''
  if (candidate.gradeReasoning?.startsWith('PARSE_ERROR')) {
    summary = 'Grading failed — see raw response below.'
  }
  try {
    if (!summary && candidate.gradeScore === null) {
      // Not yet graded — show source summary from rawProfileJson via the API
      summary = 'Not yet graded.'
    }
  } catch { /* ignore */ }

  return (
    <div className="fixed inset-0 z-50 flex">
      {/* Backdrop */}
      <div className="flex-1 bg-black/30" onClick={onClose} />

      {/* Drawer panel */}
      <div className="w-full max-w-lg bg-white shadow-2xl overflow-y-auto flex flex-col">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-gray-200 sticky top-0 bg-white z-10">
          <div>
            <h2 className="font-semibold text-gray-900 text-lg">{candidate.name}</h2>
            <p className="text-sm text-gray-500">{candidate.source ?? 'Unknown source'}</p>
          </div>
          <button onClick={onClose} className="p-1 rounded hover:bg-gray-100">
            <XIcon className="w-5 h-5 text-gray-400" />
          </button>
        </div>

        {/* Body */}
        <div className="flex-1 px-6 py-5 space-y-5">
          {/* Meta */}
          <div className="flex items-center gap-4 flex-wrap">
            <StatusBadge status={candidate.status} />
            <GradeBadge score={candidate.gradeScore} />
            {candidate.profileUrl && (
              <a
                href={candidate.profileUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="flex items-center gap-1 text-xs text-brand-600 hover:underline"
              >
                <ExternalLinkIcon className="w-3 h-3" /> View Profile
              </a>
            )}
          </div>

          {/* Contact */}
          {(candidate.email || candidate.phone) && (
            <div className="text-sm space-y-1 text-gray-600">
              {candidate.email && <p>✉ {candidate.email}</p>}
              {candidate.phone && <p>📞 {candidate.phone}</p>}
            </div>
          )}

          {/* Grade breakdown */}
          {gradeData && (
            <div className="space-y-3">
              {gradeData.recommendation && (
                <p className="text-sm text-gray-700 italic">"{gradeData.recommendation}"</p>
              )}
              {gradeData.strengths && gradeData.strengths.length > 0 && (
                <div>
                  <p className="text-xs font-semibold text-green-700 uppercase mb-1">Strengths</p>
                  <ul className="space-y-1">
                    {gradeData.strengths.map((s, i) => (
                      <li key={i} className="flex items-start gap-2 text-sm text-gray-700">
                        <CheckIcon className="w-4 h-4 text-green-500 mt-0.5 shrink-0" />
                        {s}
                      </li>
                    ))}
                  </ul>
                </div>
              )}
              {gradeData.concerns && gradeData.concerns.length > 0 && (
                <div>
                  <p className="text-xs font-semibold text-red-600 uppercase mb-1">Concerns</p>
                  <ul className="space-y-1">
                    {gradeData.concerns.map((c, i) => (
                      <li key={i} className="flex items-start gap-2 text-sm text-gray-700">
                        <XIcon className="w-4 h-4 text-red-400 mt-0.5 shrink-0" />
                        {c}
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          )}

          {!gradeData && (
            <p className="text-sm text-gray-500 italic">
              {candidate.gradeScore !== null ? candidate.gradeReasoning : 'Not yet graded.'}
            </p>
          )}
        </div>

        {/* Actions */}
        {(candidate.status === 'SOURCED' || candidate.status === 'APPROVED') && (
          <div className="px-6 py-4 border-t border-gray-200 flex gap-3">
            {candidate.status !== 'APPROVED' && (
              <button
                onClick={onApprove}
                disabled={isPending}
                className="flex-1 flex items-center justify-center gap-2 bg-green-600 hover:bg-green-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg transition-colors disabled:opacity-50"
              >
                <CheckIcon className="w-4 h-4" /> Approve
              </button>
            )}
            <button
              onClick={onReject}
              disabled={isPending}
              className="flex-1 flex items-center justify-center gap-2 border border-red-300 text-red-600 hover:bg-red-50 text-sm font-medium px-4 py-2.5 rounded-lg transition-colors disabled:opacity-50"
            >
              <XIcon className="w-4 h-4" /> Reject
            </button>
          </div>
        )}
      </div>
    </div>
  )
}

// ── Send All Approved modal ────────────────────────────────────────────────────
function SendAllModal({
  count,
  onConfirm,
  onCancel,
  loading,
  result,
}: {
  count: number
  onConfirm: () => void
  onCancel: () => void
  loading: boolean
  result: { sent: number; skipped: number; failed: number } | null
}) {
  return (
    <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 p-4">
      <div className="bg-white rounded-xl shadow-xl p-6 max-w-sm w-full">
        {result ? (
          <>
            <h3 className="font-semibold text-gray-900 mb-3">Outreach complete</h3>
            <div className="space-y-1 text-sm text-gray-700 mb-5">
              <p>✅ Sent: <strong>{result.sent}</strong></p>
              <p>⏭ Skipped (no email / already sent): <strong>{result.skipped}</strong></p>
              {result.failed > 0 && <p className="text-red-600">❌ Failed: <strong>{result.failed}</strong></p>}
            </div>
            <button onClick={onCancel} className="w-full bg-brand-600 hover:bg-brand-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg">
              Done
            </button>
          </>
        ) : (
          <>
            <h3 className="font-semibold text-gray-900 mb-2">Send outreach emails?</h3>
            <p className="text-sm text-gray-500 mb-6">
              This will send a personalised interview scheduling email to <strong>{count}</strong> approved candidate{count !== 1 ? 's' : ''}.
              Each email contains a unique scheduling link valid for 7 days.
            </p>
            <div className="flex gap-3 justify-end">
              <button onClick={onCancel} className="px-4 py-2 text-sm text-gray-600 hover:text-gray-900">Cancel</button>
              <button
                onClick={onConfirm}
                disabled={loading}
                className="px-4 py-2 text-sm bg-purple-600 hover:bg-purple-700 text-white rounded-lg disabled:opacity-50 flex items-center gap-2"
              >
                {loading && <Loader2Icon className="w-3 h-3 animate-spin" />}
                Send emails
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  )
}

// ── Main Page ──────────────────────────────────────────────────────────────────
export default function RequisitionDetail() {
  const { id } = useParams<{ id: string }>()
  const requisitionId = Number(id)
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const [selectedCandidate, setSelectedCandidate] = useState<CandidateResponse | null>(null)
  const [showSkills, setShowSkills] = useState(false)
  const [showSendAllModal, setShowSendAllModal] = useState(false)
  const [sendAllResult, setSendAllResult] = useState<{ sent: number; skipped: number; failed: number } | null>(null)

  // Load requisition details
  const { data: requisition, isLoading: reqLoading } = useQuery({
    queryKey: ['requisition', id],
    queryFn: () => requisitionsApi.get(requisitionId),
  })

  // Candidate list — refetch every 5 s while sourcing might be running
  const { data: candidates = [], isLoading: candLoading } = useQuery({
    queryKey: ['candidates', id],
    queryFn: () => sourcingApi.getCandidates(requisitionId),
    refetchInterval: 5000,
  })

  // Sourcing status — for the "Grade All" button
  const { data: status } = useQuery({
    queryKey: ['sourcing-status', id],
    queryFn: () => sourcingApi.getStatus(requisitionId),
    refetchInterval: 5000,
  })

  // Mutations
  const sourceMutation = useMutation({
    mutationFn: () => sourcingApi.triggerSource(requisitionId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['sourcing-status', id] }),
  })

  const gradeAllMutation = useMutation({
    mutationFn: () => sourcingApi.gradeAll(requisitionId),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['candidates', id] })
      queryClient.invalidateQueries({ queryKey: ['sourcing-status', id] })
    },
  })

  const sendOneMutation = useMutation({
    mutationFn: (candidateId: number) => outreachApi.sendOne(candidateId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['candidates', id] }),
  })

  const sendAllMutation = useMutation({
    mutationFn: () => outreachApi.sendAllApproved(requisitionId),
    onSuccess: (result) => {
      setSendAllResult(result)
      queryClient.invalidateQueries({ queryKey: ['candidates', id] })
      queryClient.invalidateQueries({ queryKey: ['sourcing-status', id] })
    },
  })

  const statusMutation = useMutation({
    mutationFn: ({ candidateId, newStatus }: { candidateId: number; newStatus: string }) =>
      sourcingApi.updateCandidateStatus(requisitionId, candidateId, newStatus),
    onSuccess: (updated) => {
      queryClient.setQueryData<CandidateResponse[]>(['candidates', id], (old = []) =>
        old.map(c => c.id === updated.id ? updated : c)
      )
      setSelectedCandidate(updated)
    },
  })

  if (reqLoading) {
    return (
      <Layout>
        <div className="flex justify-center py-20">
          <Loader2Icon className="w-8 h-8 animate-spin text-brand-600" />
        </div>
      </Layout>
    )
  }

  if (!requisition) {
    return (
      <Layout>
        <p className="text-red-600 text-sm">Requisition not found.</p>
      </Layout>
    )
  }

  const isSourcing = sourceMutation.isPending
  const isGrading  = gradeAllMutation.isPending
  const approvedCount = status?.approved ?? 0

  return (
    <Layout>
      {/* Back */}
      <button
        onClick={() => navigate('/dashboard')}
        className="flex items-center gap-1.5 text-sm text-gray-500 hover:text-gray-800 mb-6 transition-colors"
      >
        <ArrowLeftIcon className="w-4 h-4" /> Back to dashboard
      </button>

      {/* Requisition header */}
      <div className="flex items-start justify-between mb-6 gap-4">
        <div className="flex-1">
          <h1 className="text-2xl font-bold text-gray-900">{requisition.title}</h1>
          <p className="text-sm text-gray-500 mt-1">
            {requisition.location ?? 'Location TBD'}
            {requisition.workMode && ` · ${requisition.workMode}`}
          </p>
          <p className="text-sm text-gray-700 mt-3 max-w-2xl">{requisition.description}</p>

          {/* Skills toggle */}
          {requisition.skills.length > 0 && (
            <div className="mt-3">
              <button
                onClick={() => setShowSkills(v => !v)}
                className="flex items-center gap-1 text-xs text-gray-500 hover:text-gray-700"
              >
                {showSkills ? <ChevronUpIcon className="w-3 h-3" /> : <ChevronDownIcon className="w-3 h-3" />}
                {showSkills ? 'Hide skills' : `Show ${requisition.skills.length} required skills`}
              </button>
              {showSkills && (
                <div className="flex flex-wrap gap-1.5 mt-2">
                  {requisition.skills.map(s => (
                    <span key={s} className="bg-brand-50 text-brand-700 text-xs font-medium px-2 py-0.5 rounded">
                      {s}
                    </span>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>

        {/* Action buttons */}
        <div className="flex gap-2 shrink-0">
          {approvedCount > 0 && (
            <button
              onClick={() => { setSendAllResult(null); setShowSendAllModal(true) }}
              className="flex items-center gap-2 bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg transition-colors"
            >
              <MailIcon className="w-4 h-4" />
              Send All Approved ({approvedCount})
            </button>
          )}
          {status?.gradingAvailable && (
            <button
              onClick={() => gradeAllMutation.mutate()}
              disabled={isGrading}
              className="flex items-center gap-2 bg-purple-600 hover:bg-purple-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg transition-colors disabled:opacity-50"
            >
              {isGrading ? <Loader2Icon className="w-4 h-4 animate-spin" /> : <StarIcon className="w-4 h-4" />}
              {isGrading ? 'Grading…' : 'Grade All'}
            </button>
          )}
          <button
            onClick={() => sourceMutation.mutate()}
            disabled={isSourcing}
            className="flex items-center gap-2 bg-brand-600 hover:bg-brand-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg transition-colors disabled:opacity-50"
          >
            {isSourcing ? <Loader2Icon className="w-4 h-4 animate-spin" /> : <PlayIcon className="w-4 h-4" />}
            {isSourcing ? 'Sourcing…' : 'Find Candidates'}
          </button>
        </div>
      </div>

      {/* Sourcing triggered notice */}
      {sourceMutation.isSuccess && (
        <div className="mb-4 rounded-lg bg-blue-50 border border-blue-200 px-4 py-2 text-sm text-blue-700">
          Sourcing agent is running — candidates will appear below as they are found.
        </div>
      )}

      {/* Status summary bar */}
      {status && status.totalCandidates > 0 && (
        <div className="flex gap-4 mb-4 text-sm text-gray-600 flex-wrap">
          <span className="font-medium text-gray-900">{status.totalCandidates} candidates</span>
          {status.sourced   > 0 && <span>{status.sourced} sourced</span>}
          {status.approved  > 0 && <span className="text-green-700">{status.approved} approved</span>}
          {status.rejected  > 0 && <span className="text-red-600">{status.rejected} rejected</span>}
          {status.scheduled > 0 && <span className="text-teal-700">{status.scheduled} scheduled</span>}
        </div>
      )}

      {/* Candidate table */}
      {candLoading ? (
        <div className="flex justify-center py-16">
          <Loader2Icon className="w-6 h-6 animate-spin text-brand-600" />
        </div>
      ) : candidates.length === 0 ? (
        <div className="text-center py-16 text-gray-400 text-sm">
          No candidates yet. Click "Find Candidates" to start the AI sourcing agent.
        </div>
      ) : (
        <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
          <table className="w-full text-sm">
            <thead className="bg-gray-50 border-b border-gray-200">
              <tr>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Name</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Source</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Grade</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Status</th>
                <th className="px-6 py-3 w-32" />
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {candidates.map(c => (
                <tr
                  key={c.id}
                  onClick={() => setSelectedCandidate(c)}
                  className="hover:bg-gray-50 transition-colors cursor-pointer"
                >
                  <td className="px-6 py-4">
                    <p className="font-medium text-gray-900">{c.name}</p>
                    {c.email && <p className="text-xs text-gray-400 mt-0.5">{c.email}</p>}
                  </td>
                  <td className="px-6 py-4 text-gray-600">{c.source ?? '—'}</td>
                  <td className="px-6 py-4"><GradeBadge score={c.gradeScore} /></td>
                  <td className="px-6 py-4"><StatusBadge status={c.status} /></td>
                  <td className="px-6 py-4">
                    <div className="flex items-center gap-1 justify-end" onClick={e => e.stopPropagation()}>
                      {c.status === 'SOURCED' && (
                        <button
                          onClick={() => statusMutation.mutate({ candidateId: c.id, newStatus: 'APPROVED' })}
                          disabled={statusMutation.isPending}
                          title="Approve"
                          className="p-1.5 text-gray-400 hover:text-green-600 hover:bg-green-50 rounded transition-colors"
                        >
                          <CheckIcon className="w-4 h-4" />
                        </button>
                      )}
                      {c.status === 'APPROVED' && c.email && (
                        <button
                          onClick={() => sendOneMutation.mutate(c.id)}
                          disabled={sendOneMutation.isPending}
                          title="Send outreach email"
                          className="p-1.5 text-gray-400 hover:text-indigo-600 hover:bg-indigo-50 rounded transition-colors"
                        >
                          <MailIcon className="w-4 h-4" />
                        </button>
                      )}
                      {(c.status === 'SOURCED' || c.status === 'APPROVED') && (
                        <button
                          onClick={() => statusMutation.mutate({ candidateId: c.id, newStatus: 'REJECTED' })}
                          disabled={statusMutation.isPending}
                          title="Reject"
                          className="p-1.5 text-gray-400 hover:text-red-600 hover:bg-red-50 rounded transition-colors"
                        >
                          <XIcon className="w-4 h-4" />
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* Candidate drawer */}
      {selectedCandidate && (
        <CandidateDrawer
          candidate={selectedCandidate}
          onClose={() => setSelectedCandidate(null)}
          onApprove={() => statusMutation.mutate({ candidateId: selectedCandidate.id, newStatus: 'APPROVED' })}
          onReject={() => statusMutation.mutate({ candidateId: selectedCandidate.id, newStatus: 'REJECTED' })}
          isPending={statusMutation.isPending}
        />
      )}
    </Layout>
  )
}
