import { useState, useEffect } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Loader2Icon, XIcon, ArrowLeftIcon } from 'lucide-react'
import Layout from '@/components/Layout'
import { requisitionsApi } from '@/api/client'
import type { CreateRequisitionRequest, UpdateRequisitionRequest, WorkMode, RequisitionStatus } from '@/types'

// ── Skill tag input ────────────────────────────────────────────────────────────
// Press Enter or comma to add a tag. Click × to remove.
function SkillTagInput({ value, onChange }: { value: string[]; onChange: (v: string[]) => void }) {
  const [input, setInput] = useState('')

  function addTag() {
    const tag = input.trim().replace(/,+$/, '')
    if (tag && !value.includes(tag)) onChange([...value, tag])
    setInput('')
  }

  function onKeyDown(e: React.KeyboardEvent) {
    if (e.key === 'Enter' || e.key === ',') {
      e.preventDefault()
      addTag()
    } else if (e.key === 'Backspace' && !input && value.length) {
      onChange(value.slice(0, -1))
    }
  }

  return (
    <div className="border border-gray-300 rounded-lg px-3 py-2 flex flex-wrap gap-2 focus-within:ring-2 focus-within:ring-brand-500 min-h-[42px]">
      {value.map(tag => (
        <span key={tag} className="flex items-center gap-1 bg-brand-100 text-brand-700 text-xs font-medium px-2 py-1 rounded">
          {tag}
          <button type="button" onClick={() => onChange(value.filter(t => t !== tag))} className="hover:text-brand-900">
            <XIcon className="w-3 h-3" />
          </button>
        </span>
      ))}
      <input
        value={input}
        onChange={e => setInput(e.target.value)}
        onKeyDown={onKeyDown}
        onBlur={addTag}
        placeholder={value.length === 0 ? 'Type a skill and press Enter…' : ''}
        className="flex-1 min-w-[120px] text-sm outline-none bg-transparent"
      />
    </div>
  )
}

// ── Form ───────────────────────────────────────────────────────────────────────
export default function RequisitionForm() {
  const { id }       = useParams<{ id: string }>()
  const isEdit       = !!id
  const navigate     = useNavigate()
  const queryClient  = useQueryClient()

  const [title,      setTitle]      = useState('')
  const [description,setDescription]= useState('')
  const [skills,     setSkills]     = useState<string[]>([])
  const [minExp,     setMinExp]     = useState<string>('')
  const [location,   setLocation]   = useState('')
  const [workMode,   setWorkMode]   = useState<WorkMode | ''>('')
  const [status,     setStatus]     = useState<RequisitionStatus>('DRAFT')
  const [error,      setError]      = useState<string | null>(null)

  // Load existing requisition when editing
  const { data: existing } = useQuery({
    queryKey: ['requisition', id],
    queryFn: () => requisitionsApi.get(Number(id)),
    enabled: isEdit,
  })

  useEffect(() => {
    if (existing) {
      setTitle(existing.title)
      setDescription(existing.description)
      setSkills(existing.skills ?? [])
      setMinExp(existing.minExperienceYears?.toString() ?? '')
      setLocation(existing.location ?? '')
      setWorkMode((existing.workMode ?? '') as WorkMode | '')
      setStatus(existing.status)
    }
  }, [existing])

  const createMutation = useMutation({
    mutationFn: (data: CreateRequisitionRequest) => requisitionsApi.create(data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['requisitions'] })
      navigate('/dashboard')
    },
    onError: (err: Error) => setError(err.message),
  })

  const updateMutation = useMutation({
    mutationFn: (data: UpdateRequisitionRequest) => requisitionsApi.update(Number(id), data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['requisitions'] })
      navigate('/dashboard')
    },
    onError: (err: Error) => setError(err.message),
  })

  const isPending = createMutation.isPending || updateMutation.isPending

  function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    const payload = {
      title:              title.trim(),
      description:        description.trim(),
      skills,
      minExperienceYears: minExp ? Number(minExp) : null,
      location:           location.trim() || null,
      workMode:           workMode || null,
    }
    if (isEdit) {
      updateMutation.mutate({ ...payload, status })
    } else {
      createMutation.mutate(payload)
    }
  }

  return (
    <Layout>
      {/* Back link */}
      <button
        onClick={() => navigate('/dashboard')}
        className="flex items-center gap-1.5 text-sm text-gray-500 hover:text-gray-800 mb-6 transition-colors"
      >
        <ArrowLeftIcon className="w-4 h-4" />
        Back to dashboard
      </button>

      <div className="max-w-2xl">
        <h1 className="text-2xl font-bold text-gray-900 mb-1">
          {isEdit ? 'Edit Requisition' : 'New Requisition'}
        </h1>
        <p className="text-sm text-gray-500 mb-8">
          {isEdit ? 'Update the job details below.' : 'Fill in the job details. The AI sourcing agent uses these to find matching candidates.'}
        </p>

        <form onSubmit={handleSubmit} className="space-y-6">
          {/* Title */}
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Job title *</label>
            <input
              value={title}
              onChange={e => setTitle(e.target.value)}
              required
              className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
              placeholder="e.g. Senior Backend Engineer"
            />
          </div>

          {/* Description */}
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Job description *</label>
            <textarea
              value={description}
              onChange={e => setDescription(e.target.value)}
              required
              rows={5}
              className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 resize-y"
              placeholder="Describe the role, responsibilities, and what success looks like…"
            />
          </div>

          {/* Skills */}
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Required skills</label>
            <SkillTagInput value={skills} onChange={setSkills} />
            <p className="text-xs text-gray-400 mt-1">Press Enter or comma after each skill</p>
          </div>

          {/* Two-column row */}
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Min. experience (years)</label>
              <input
                type="number"
                min={0}
                max={30}
                value={minExp}
                onChange={e => setMinExp(e.target.value)}
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
                placeholder="e.g. 3"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Work mode</label>
              <select
                value={workMode}
                onChange={e => setWorkMode(e.target.value as WorkMode | '')}
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 bg-white"
              >
                <option value="">— Any —</option>
                <option value="REMOTE">Remote</option>
                <option value="HYBRID">Hybrid</option>
                <option value="ONSITE">On-site</option>
              </select>
            </div>
          </div>

          {/* Location */}
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Location</label>
            <input
              value={location}
              onChange={e => setLocation(e.target.value)}
              className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
              placeholder="e.g. Bengaluru, India or Remote (IST)"
            />
          </div>

          {/* Status — only shown when editing */}
          {isEdit && (
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Status</label>
              <select
                value={status}
                onChange={e => setStatus(e.target.value as RequisitionStatus)}
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500 bg-white"
              >
                <option value="DRAFT">Draft</option>
                <option value="ACTIVE">Active</option>
                <option value="CLOSED">Closed</option>
              </select>
            </div>
          )}

          {error && (
            <div className="rounded-lg bg-red-50 border border-red-200 px-4 py-2 text-sm text-red-700">
              {error}
            </div>
          )}

          <div className="flex gap-3 pt-2">
            <button
              type="submit"
              disabled={isPending}
              className="flex items-center gap-2 bg-brand-600 hover:bg-brand-700 text-white text-sm font-medium px-6 py-2.5 rounded-lg transition-colors disabled:opacity-50"
            >
              {isPending && <Loader2Icon className="w-4 h-4 animate-spin" />}
              {isPending ? 'Saving…' : isEdit ? 'Save changes' : 'Create requisition'}
            </button>
            <button
              type="button"
              onClick={() => navigate('/dashboard')}
              className="text-sm text-gray-600 hover:text-gray-900 px-4 py-2.5 transition-colors"
            >
              Cancel
            </button>
          </div>
        </form>
      </div>
    </Layout>
  )
}
