// ── AuditLog Page ──────────────────────────────────────────────────────────────
// Paginated, filterable audit log table for recruiter visibility.
// Filters: entityType (select) + action (text search).
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { dashboardApi } from '@/api/client'
import type { AuditLogEntry } from '@/types'
import Layout from '@/components/Layout'
import { Loader2Icon, ChevronLeftIcon, ChevronRightIcon, SearchIcon } from 'lucide-react'

const ENTITY_TYPES = ['', 'Candidate', 'JobRequisition', 'Interview', 'Conversation']

function ActionChip({ action }: { action: string }) {
  const color = action.startsWith('TOOL_')   ? 'bg-purple-100 text-purple-700'
              : action.startsWith('TOKEN_')  ? 'bg-yellow-100 text-yellow-700'
              : action.includes('SCHEDULED') ? 'bg-green-100 text-green-700'
              : action.includes('REJECTED')  ? 'bg-red-100 text-red-700'
              : action.includes('SENT')      ? 'bg-blue-100 text-blue-700'
              : 'bg-gray-100 text-gray-600'
  return (
    <span className={`inline-block text-xs font-medium px-2 py-0.5 rounded-full ${color}`}>
      {action}
    </span>
  )
}

function DetailsCell({ json }: { json: string | null }) {
  if (!json) return <span className="text-gray-300">—</span>
  try {
    const obj = JSON.parse(json)
    return (
      <span className="text-xs text-gray-500 truncate max-w-xs block" title={JSON.stringify(obj, null, 2)}>
        {JSON.stringify(obj)}
      </span>
    )
  } catch {
    return <span className="text-xs text-gray-500 truncate max-w-xs block">{json}</span>
  }
}

export default function AuditLog() {
  const [page,       setPage]       = useState(0)
  const [entityType, setEntityType] = useState('')
  const [action,     setAction]     = useState('')
  const [actionInput, setActionInput] = useState('')

  const { data, isLoading, error } = useQuery({
    queryKey: ['audit-log', page, entityType, action],
    queryFn:  () => dashboardApi.getAuditLog({ page, size: 50, entityType: entityType || undefined, action: action || undefined }),
    placeholderData: prev => prev,
  })

  function handleSearch() {
    setAction(actionInput)
    setPage(0)
  }

  function handleEntityChange(val: string) {
    setEntityType(val)
    setPage(0)
  }

  const entries: AuditLogEntry[] = data?.content ?? []
  const totalPages = data?.totalPages ?? 1
  const totalElements = data?.totalElements ?? 0

  const fmt = (iso: string) =>
    new Date(iso).toLocaleString('en-IN', {
      day: 'numeric', month: 'short', year: 'numeric',
      hour: '2-digit', minute: '2-digit', second: '2-digit'
    })

  return (
    <Layout>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Audit Log</h1>
          <p className="text-sm text-gray-500 mt-0.5">All system actions — latest first</p>
        </div>
      </div>

      {/* Filters */}
      <div className="flex flex-wrap gap-3 mb-4">
        <select
          value={entityType}
          onChange={e => handleEntityChange(e.target.value)}
          className="border border-gray-200 rounded-lg px-3 py-2 text-sm text-gray-700 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-400"
        >
          {ENTITY_TYPES.map(t => (
            <option key={t} value={t}>{t || 'All entity types'}</option>
          ))}
        </select>

        <div className="flex gap-2">
          <input
            type="text"
            value={actionInput}
            onChange={e => setActionInput(e.target.value)}
            onKeyDown={e => e.key === 'Enter' && handleSearch()}
            placeholder="Filter by action (e.g. TOOL_)"
            className="border border-gray-200 rounded-lg px-3 py-2 text-sm text-gray-700 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-400 w-64"
          />
          <button
            onClick={handleSearch}
            className="flex items-center gap-1 px-3 py-2 bg-indigo-600 hover:bg-indigo-700 text-white text-sm rounded-lg transition-colors"
          >
            <SearchIcon className="w-3.5 h-3.5" />
            Search
          </button>
          {(entityType || action) && (
            <button
              onClick={() => { setEntityType(''); setActionInput(''); setAction(''); setPage(0) }}
              className="px-3 py-2 border border-gray-200 text-sm text-gray-500 hover:text-gray-700 rounded-lg transition-colors"
            >
              Clear
            </button>
          )}
        </div>
      </div>

      {isLoading && (
        <div className="flex justify-center py-20">
          <Loader2Icon className="w-8 h-8 animate-spin text-indigo-600" />
        </div>
      )}

      {error && (
        <div className="p-8 text-red-600 text-sm">Failed to load audit log.</div>
      )}

      {!isLoading && !error && (
        <>
          <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
            <table className="w-full text-sm">
              <thead className="bg-gray-50 border-b border-gray-200">
                <tr>
                  <th className="text-left px-4 py-3 font-medium text-gray-500 text-xs uppercase tracking-wide">Time</th>
                  <th className="text-left px-4 py-3 font-medium text-gray-500 text-xs uppercase tracking-wide">Entity</th>
                  <th className="text-left px-4 py-3 font-medium text-gray-500 text-xs uppercase tracking-wide">ID</th>
                  <th className="text-left px-4 py-3 font-medium text-gray-500 text-xs uppercase tracking-wide">Action</th>
                  <th className="text-left px-4 py-3 font-medium text-gray-500 text-xs uppercase tracking-wide">Actor</th>
                  <th className="text-left px-4 py-3 font-medium text-gray-500 text-xs uppercase tracking-wide">Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100">
                {entries.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="text-center py-12 text-gray-400 text-sm">No audit log entries found.</td>
                  </tr>
                ) : (
                  entries.map(entry => (
                    <tr key={entry.id} className="hover:bg-gray-50 transition-colors">
                      <td className="px-4 py-3 text-gray-500 whitespace-nowrap text-xs">{fmt(entry.createdAt)}</td>
                      <td className="px-4 py-3 text-gray-700">{entry.entityType}</td>
                      <td className="px-4 py-3 text-gray-500">{entry.entityId}</td>
                      <td className="px-4 py-3"><ActionChip action={entry.action} /></td>
                      <td className="px-4 py-3 text-gray-500">{entry.actor ?? '—'}</td>
                      <td className="px-4 py-3"><DetailsCell json={entry.detailsJson} /></td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>

          {/* Pagination */}
          <div className="flex items-center justify-between mt-4 text-sm text-gray-500">
            <span>{totalElements} total entries</span>
            <div className="flex items-center gap-2">
              <button
                onClick={() => setPage(p => Math.max(0, p - 1))}
                disabled={page === 0}
                className="p-1.5 rounded border border-gray-200 hover:bg-gray-50 disabled:opacity-40 transition-colors"
              >
                <ChevronLeftIcon className="w-4 h-4" />
              </button>
              <span>Page {page + 1} of {totalPages || 1}</span>
              <button
                onClick={() => setPage(p => Math.min(totalPages - 1, p + 1))}
                disabled={page >= totalPages - 1}
                className="p-1.5 rounded border border-gray-200 hover:bg-gray-50 disabled:opacity-40 transition-colors"
              >
                <ChevronRightIcon className="w-4 h-4" />
              </button>
            </div>
          </div>
        </>
      )}
    </Layout>
  )
}
