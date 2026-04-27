// ── StatusBadge ────────────────────────────────────────────────────────────────
// Coloured pill that shows a job or candidate status at a glance.

type Status = string

// Map each status string to Tailwind colour classes
const statusStyles: Record<string, string> = {
  // Job statuses
  DRAFT:                'bg-gray-100 text-gray-700',
  SOURCING:             'bg-blue-100 text-blue-700',
  REVIEWING:            'bg-yellow-100 text-yellow-700',
  CLOSED:               'bg-gray-200 text-gray-500',
  // Candidate statuses
  SOURCED:              'bg-blue-50 text-blue-600',
  GRADED:               'bg-purple-100 text-purple-700',
  SHORTLISTED:          'bg-green-100 text-green-700',
  REJECTED:             'bg-red-100 text-red-600',
  OUTREACH_SENT:        'bg-orange-100 text-orange-700',
  INTERVIEW_SCHEDULED:  'bg-teal-100 text-teal-700',
  HIRED:                'bg-emerald-100 text-emerald-700',
  // Interview statuses
  PENDING:              'bg-gray-100 text-gray-600',
  SCHEDULED:            'bg-green-100 text-green-700',
  COMPLETED:            'bg-blue-100 text-blue-700',
  CANCELLED:            'bg-red-100 text-red-600',
}

// Human-readable labels
const statusLabels: Record<string, string> = {
  DRAFT: 'Draft',
  SOURCING: 'Sourcing',
  REVIEWING: 'Reviewing',
  CLOSED: 'Closed',
  SOURCED: 'Sourced',
  GRADED: 'Graded',
  SHORTLISTED: 'Shortlisted',
  REJECTED: 'Rejected',
  OUTREACH_SENT: 'Outreach Sent',
  INTERVIEW_SCHEDULED: 'Interview Scheduled',
  HIRED: 'Hired',
  PENDING: 'Pending',
  SCHEDULED: 'Scheduled',
  COMPLETED: 'Completed',
  CANCELLED: 'Cancelled',
}

interface StatusBadgeProps {
  status: Status
  size?: 'sm' | 'md'
}


export default function StatusBadge({ status, size = 'md' }: StatusBadgeProps) {
  const colourClass = statusStyles[status] ?? 'bg-gray-100 text-gray-600'
  const label = statusLabels[status] ?? status
  const sizeClass = size === 'sm' ? 'text-xs px-2 py-0.5' : 'text-xs font-medium px-2.5 py-1'

  return (
    <span className={`inline-flex items-center rounded-full font-medium ${colourClass} ${sizeClass}`}>
      {label}
    </span>
  )
}
