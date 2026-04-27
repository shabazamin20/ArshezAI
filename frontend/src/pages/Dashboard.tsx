import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2Icon, BriefcaseIcon, PlusIcon, PencilIcon, Trash2Icon, CalendarDaysIcon } from 'lucide-react'
import Layout from '@/components/Layout'
import { requisitionsApi, googleApi } from '@/api/client'
import type { Requisition } from '@/types'

// ── Status badge ──────────────────────────────────────────────────────────────
function StatusBadge({ status }: { status: string }) {
  const styles: Record<string, string> = {
    DRAFT:  'bg-gray-100 text-gray-700',
    ACTIVE: 'bg-green-100 text-green-700',
    CLOSED: 'bg-red-100 text-red-600',
  }
  return (
    <span className={`inline-flex px-2.5 py-0.5 rounded-full text-xs font-medium ${styles[status] ?? 'bg-gray-100 text-gray-700'}`}>
      {status}
    </span>
  )
}

// ── Delete confirmation modal ─────────────────────────────────────────────────
function DeleteModal({ onConfirm, onCancel, loading }: { onConfirm: () => void; onCancel: () => void; loading: boolean }) {
  return (
    <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 p-4">
      <div className="bg-white rounded-xl shadow-xl p-6 max-w-sm w-full">
        <h3 className="font-semibold text-gray-900 mb-2">Delete requisition?</h3>
        <p className="text-sm text-gray-500 mb-6">
          This permanently deletes the requisition and all its candidates. Cannot be undone.
        </p>
        <div className="flex gap-3 justify-end">
          <button onClick={onCancel} className="px-4 py-2 text-sm text-gray-600 hover:text-gray-900">Cancel</button>
          <button
            onClick={onConfirm}
            disabled={loading}
            className="px-4 py-2 text-sm bg-red-600 hover:bg-red-700 text-white rounded-lg disabled:opacity-50 flex items-center gap-2"
          >
            {loading && <Loader2Icon className="w-3 h-3 animate-spin" />}
            Delete
          </button>
        </div>
      </div>
    </div>
  )
}

// ── Main Dashboard ────────────────────────────────────────────────────────────
export default function Dashboard() {
  const navigate    = useNavigate()
  const queryClient = useQueryClient()
  const [deleteId,  setDeleteId] = useState<number | null>(null)

  const { data: requisitions, isLoading, isError } = useQuery({
    queryKey: ['requisitions'],
    queryFn: requisitionsApi.list,
  })

  const { data: calendarStatus } = useQuery({
    queryKey: ['google-calendar-status'],
    queryFn: googleApi.getStatus,
    retry: false,
  })

  const [connectingCalendar, setConnectingCalendar] = useState(false)
  const handleConnectCalendar = async () => {
    setConnectingCalendar(true)
    try {
      const { authUrl } = await googleApi.getConnectUrl()
      window.location.href = authUrl
    } catch {
      setConnectingCalendar(false)
    }
  }

  const deleteMutation = useMutation({
    mutationFn: (id: number) => requisitionsApi.delete(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['requisitions'] })
      setDeleteId(null)
    },
  })

  const fmt = (iso: string) =>
    new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })

  return (
    <Layout>
      {/* Header */}
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Job Requisitions</h1>
          <p className="text-sm text-gray-500 mt-0.5">Manage your open roles and candidate pipelines</p>
        </div>
        <button
          onClick={() => navigate('/requisitions/new')}
          className="flex items-center gap-2 bg-brand-600 hover:bg-brand-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg transition-colors"
        >
          <PlusIcon className="w-4 h-4" />
          New Requisition
        </button>
      </div>

      {/* Google Calendar connect banner */}
      {calendarStatus && !calendarStatus.connected && (
        <div className="mb-6 flex items-center justify-between bg-indigo-50 border border-indigo-200 rounded-xl px-5 py-4">
          <div className="flex items-center gap-3">
            <CalendarDaysIcon className="w-5 h-5 text-indigo-500 shrink-0" />
            <div>
              <p className="text-sm font-medium text-indigo-900">Connect Google Calendar</p>
              <p className="text-xs text-indigo-600 mt-0.5">Required to auto-create Google Meet links when candidates book interviews.</p>
            </div>
          </div>
          <button
            onClick={handleConnectCalendar}
            disabled={connectingCalendar}
            className="flex items-center gap-2 bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium px-4 py-2 rounded-lg transition-colors disabled:opacity-60 shrink-0 ml-4"
          >
            {connectingCalendar && <Loader2Icon className="w-3.5 h-3.5 animate-spin" />}
            Connect Calendar
          </button>
        </div>
      )}

      {/* Loading */}
      {isLoading && (
        <div className="flex justify-center py-20">
          <Loader2Icon className="w-8 h-8 animate-spin text-brand-600" />
        </div>
      )}

      {/* Error */}
      {isError && (
        <div className="text-center py-20 text-red-600 text-sm">
          Failed to load requisitions. Please refresh the page.
        </div>
      )}

      {/* Empty state */}
      {!isLoading && !isError && requisitions?.length === 0 && (
        <div className="text-center py-20">
          <BriefcaseIcon className="w-12 h-12 text-gray-300 mx-auto mb-4" />
          <h3 className="text-gray-600 font-medium mb-1">No requisitions yet</h3>
          <p className="text-gray-400 text-sm mb-6">Create your first job requisition to start sourcing candidates.</p>
          <button
            onClick={() => navigate('/requisitions/new')}
            className="bg-brand-600 hover:bg-brand-700 text-white text-sm font-medium px-4 py-2.5 rounded-lg transition-colors"
          >
            Create requisition
          </button>
        </div>
      )}

      {/* Table */}
      {requisitions && requisitions.length > 0 && (
        <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
          <table className="w-full text-sm">
            <thead className="bg-gray-50 border-b border-gray-200">
              <tr>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Title</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Status</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Location</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Mode</th>
                <th className="text-left px-6 py-3 font-medium text-gray-500 uppercase text-xs tracking-wide">Created</th>
                <th className="px-6 py-3 w-24" />
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {(requisitions as Requisition[]).map(req => (
                <tr key={req.id} onClick={() => navigate(`/requisitions/${req.id}`)} className="hover:bg-gray-50 transition-colors cursor-pointer">
                  <td className="px-6 py-4">
                    <p className="font-medium text-gray-900">{req.title}</p>
                    {req.skills.length > 0 && (
                      <p className="text-xs text-gray-400 mt-0.5">
                        {req.skills.slice(0, 4).join(' · ')}{req.skills.length > 4 ? ` +${req.skills.length - 4} more` : ''}
                      </p>
                    )}
                  </td>
                  <td className="px-6 py-4"><StatusBadge status={req.status} /></td>
                  <td className="px-6 py-4 text-gray-600">{req.location ?? '—'}</td>
                  <td className="px-6 py-4 text-gray-600">{req.workMode ?? '—'}</td>
                  <td className="px-6 py-4 text-gray-500">{fmt(req.createdAt)}</td>
                  <td className="px-6 py-4" onClick={e => e.stopPropagation()}>
                    <div className="flex items-center gap-1 justify-end">
                      <button
                        onClick={() => navigate(`/requisitions/${req.id}/edit`)}
                        title="Edit"
                        className="p-1.5 text-gray-400 hover:text-brand-600 hover:bg-brand-50 rounded transition-colors"
                      >
                        <PencilIcon className="w-4 h-4" />
                      </button>
                      <button
                        onClick={() => setDeleteId(req.id)}
                        title="Delete"
                        className="p-1.5 text-gray-400 hover:text-red-600 hover:bg-red-50 rounded transition-colors"
                      >
                        <Trash2Icon className="w-4 h-4" />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {deleteId !== null && (
        <DeleteModal
          loading={deleteMutation.isPending}
          onConfirm={() => deleteMutation.mutate(deleteId)}
          onCancel={() => setDeleteId(null)}
        />
      )}
    </Layout>
  )
}
