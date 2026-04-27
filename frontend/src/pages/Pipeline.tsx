// ── Pipeline Page ──────────────────────────────────────────────────────────────
// Kanban-style view of all candidates across all requisitions for this recruiter.
// Columns: SOURCED → APPROVED → CONTACTED → SCHEDULED → REJECTED / DECLINED
//
// No drag-and-drop library needed — each card has inline action buttons.
// Status updates call the same PATCH endpoint used in RequisitionDetail.
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { dashboardApi, sourcingApi } from '@/api/client'
import type { CandidateResponse, CandidateStatus } from '@/types'
import { Loader2Icon, UserIcon, StarIcon } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import Layout from '@/components/Layout'

const COLUMNS: { status: CandidateStatus; label: string; color: string }[] = [
  { status: 'SOURCED',   label: 'Sourced',   color: 'bg-gray-100 border-gray-300' },
  { status: 'APPROVED',  label: 'Approved',  color: 'bg-blue-50 border-blue-300' },
  { status: 'CONTACTED', label: 'Contacted', color: 'bg-yellow-50 border-yellow-300' },
  { status: 'SCHEDULED', label: 'Scheduled', color: 'bg-green-50 border-green-300' },
  { status: 'REJECTED',  label: 'Rejected',  color: 'bg-red-50 border-red-300' },
  { status: 'DECLINED',  label: 'Declined',  color: 'bg-purple-50 border-purple-300' },
]

function GradeChip({ score }: { score: number | null }) {
  if (score === null) return null
  const color = score >= 75 ? 'bg-green-100 text-green-700'
              : score >= 50 ? 'bg-yellow-100 text-yellow-700'
              : 'bg-red-100 text-red-700'
  return (
    <span className={`inline-flex items-center gap-0.5 text-xs font-semibold px-1.5 py-0.5 rounded ${color}`}>
      <StarIcon className="w-3 h-3" />{score}
    </span>
  )
}

function CandidateCard({ c, onStatusChange }: {
  c: CandidateResponse
  onStatusChange: (candidateId: number, status: CandidateStatus) => void
}) {
  const navigate = useNavigate()

  return (
    <div
      className="bg-white rounded-lg border border-gray-200 p-3 shadow-sm hover:shadow cursor-pointer"
      onClick={() => navigate(`/requisitions/${c.requisitionId}`)}
    >
      <div className="flex items-start justify-between gap-2 mb-1">
        <p className="font-medium text-gray-900 text-sm leading-tight">{c.name}</p>
        <GradeChip score={c.gradeScore} />
      </div>
      <p className="text-xs text-gray-400 truncate mb-2">{c.email || 'No email'}</p>

      {/* Quick action buttons */}
      <div className="flex flex-wrap gap-1 mt-1" onClick={e => e.stopPropagation()}>
        {c.status === 'SOURCED' && (
          <button onClick={() => onStatusChange(c.id, 'APPROVED')}
            className="text-xs bg-blue-600 hover:bg-blue-700 text-white px-2 py-0.5 rounded transition-colors">
            Approve
          </button>
        )}
        {c.status === 'SOURCED' && (
          <button onClick={() => onStatusChange(c.id, 'REJECTED')}
            className="text-xs bg-red-500 hover:bg-red-600 text-white px-2 py-0.5 rounded transition-colors">
            Reject
          </button>
        )}
        {c.status === 'APPROVED' && (
          <button onClick={() => onStatusChange(c.id, 'SOURCED')}
            className="text-xs bg-gray-400 hover:bg-gray-500 text-white px-2 py-0.5 rounded transition-colors">
            Undo
          </button>
        )}
      </div>
    </div>
  )
}

export default function Pipeline() {
  const queryClient = useQueryClient()

  const { data: pipeline, isLoading, error } = useQuery({
    queryKey: ['pipeline'],
    queryFn: () => dashboardApi.getPipeline(),
    refetchInterval: 30_000,
  })

  const statusMutation = useMutation({
    mutationFn: ({ candidateId, reqId, status }: {
      candidateId: number; reqId: number; status: CandidateStatus
    }) => sourcingApi.updateCandidateStatus(reqId, candidateId, status),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['pipeline'] }),
  })

  const grouped = pipeline ?? {}

  return (
    <Layout>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Candidate Pipeline</h1>
          <p className="text-sm text-gray-500 mt-0.5">All candidates across your active requisitions</p>
        </div>
      </div>

      {isLoading && (
        <div className="flex items-center justify-center h-64">
          <Loader2Icon className="w-8 h-8 animate-spin text-indigo-600" />
        </div>
      )}

      {error && (
        <div className="p-8 text-red-600 text-sm">Failed to load pipeline.</div>
      )}

      {!isLoading && !error && (
        <div className="grid grid-cols-2 md:grid-cols-3 xl:grid-cols-6 gap-3">
          {COLUMNS.map(col => {
            const candidates: CandidateResponse[] = grouped[col.status] ?? []
            return (
              <div key={col.status} className={`rounded-xl border-2 ${col.color} p-3 min-w-0`}>
                <div className="flex items-center justify-between mb-3">
                  <h2 className="font-semibold text-gray-700 text-sm">{col.label}</h2>
                  <span className="bg-white text-gray-600 text-xs font-bold px-2 py-0.5 rounded-full border">
                    {candidates.length}
                  </span>
                </div>
                <div className="space-y-2">
                  {candidates.length === 0 ? (
                    <div className="text-center py-6 text-gray-400 text-xs">
                      <UserIcon className="w-6 h-6 mx-auto mb-1 opacity-40" />
                      No candidates
                    </div>
                  ) : (
                    candidates.map(c => (
                      <CandidateCard
                        key={c.id}
                        c={c}
                        onStatusChange={(candidateId, status) =>
                          statusMutation.mutate({ candidateId, reqId: c.requisitionId, status })
                        }
                      />
                    ))
                  )}
                </div>
              </div>
            )
          })}
        </div>
      )}
    </Layout>
  )
}
