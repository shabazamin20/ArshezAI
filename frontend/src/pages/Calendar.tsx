// ── Calendar Page ──────────────────────────────────────────────────────────────
// Week view of all CONFIRMED interviews for the logged-in recruiter.
// Uses dashboardApi.getInterviews() — polled every 60 s.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { dashboardApi } from '@/api/client'
import type { InterviewResponse } from '@/types'
import Layout from '@/components/Layout'
import { Loader2Icon, ChevronLeftIcon, ChevronRightIcon, VideoIcon, CalendarIcon } from 'lucide-react'

// ── Week helpers ───────────────────────────────────────────────────────────────

function startOfWeek(d: Date): Date {
  const copy = new Date(d)
  const day  = copy.getDay() // 0=Sun
  copy.setDate(copy.getDate() - day)
  copy.setHours(0, 0, 0, 0)
  return copy
}

function addDays(d: Date, n: number): Date {
  const copy = new Date(d)
  copy.setDate(copy.getDate() + n)
  return copy
}

function sameDay(a: Date, b: Date) {
  return a.getFullYear() === b.getFullYear() &&
         a.getMonth()    === b.getMonth()    &&
         a.getDate()     === b.getDate()
}

const DAY_LABELS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']
const MONTH_FMT  = new Intl.DateTimeFormat('en-IN', { month: 'long', year: 'numeric' })

// ── Interview card ─────────────────────────────────────────────────────────────

function InterviewCard({ iv }: { iv: InterviewResponse }) {
  const start = new Date(iv.slotStart)
  const end   = new Date(iv.slotEnd)
  const timeStr = `${start.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', hour12: true })} – ${end.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', hour12: true })}`

  return (
    <div className="rounded-lg bg-indigo-600 text-white text-xs p-2 mb-1 shadow-sm">
      <p className="font-semibold truncate">{iv.candidateName}</p>
      <p className="text-indigo-200 truncate">{iv.requisitionTitle}</p>
      <p className="text-indigo-300 mt-0.5">{timeStr}</p>
      {iv.meetingLink && (
        <a
          href={iv.meetingLink}
          target="_blank"
          rel="noopener noreferrer"
          onClick={e => e.stopPropagation()}
          className="inline-flex items-center gap-0.5 text-indigo-100 hover:text-white mt-1 underline underline-offset-2"
        >
          <VideoIcon className="w-3 h-3" />
          Join Meet
        </a>
      )}
    </div>
  )
}

// ── Main ───────────────────────────────────────────────────────────────────────

export default function Calendar() {
  const [weekStart, setWeekStart] = useState(() => startOfWeek(new Date()))

  const { data: interviews = [], isLoading, error } = useQuery({
    queryKey: ['interviews'],
    queryFn:  () => dashboardApi.getInterviews(),
    refetchInterval: 60_000,
  })

  const days = Array.from({ length: 7 }, (_, i) => addDays(weekStart, i))
  const today = new Date()

  function byDay(day: Date): InterviewResponse[] {
    return interviews.filter(iv => sameDay(new Date(iv.slotStart), day))
  }

  return (
    <Layout>
      <div className="flex items-center justify-between mb-6">
        <div>
          <h1 className="text-2xl font-bold text-gray-900">Interview Calendar</h1>
          <p className="text-sm text-gray-500 mt-0.5">Confirmed interviews this week</p>
        </div>
        <div className="flex items-center gap-2">
          <button
            onClick={() => setWeekStart(w => addDays(w, -7))}
            className="p-2 rounded-lg border border-gray-200 hover:bg-gray-50 transition-colors"
          >
            <ChevronLeftIcon className="w-4 h-4 text-gray-600" />
          </button>
          <span className="text-sm font-medium text-gray-700 min-w-36 text-center">
            {MONTH_FMT.format(weekStart)}
          </span>
          <button
            onClick={() => setWeekStart(w => addDays(w, 7))}
            className="p-2 rounded-lg border border-gray-200 hover:bg-gray-50 transition-colors"
          >
            <ChevronRightIcon className="w-4 h-4 text-gray-600" />
          </button>
          <button
            onClick={() => setWeekStart(startOfWeek(new Date()))}
            className="ml-2 text-xs px-3 py-1.5 border border-gray-200 rounded-lg hover:bg-gray-50 transition-colors text-gray-600"
          >
            Today
          </button>
        </div>
      </div>

      {isLoading && (
        <div className="flex justify-center py-20">
          <Loader2Icon className="w-8 h-8 animate-spin text-indigo-600" />
        </div>
      )}

      {error && (
        <div className="p-8 text-red-600 text-sm">Failed to load interviews.</div>
      )}

      {!isLoading && !error && (
        <>
          {/* Week grid */}
          <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
            {/* Day headers */}
            <div className="grid grid-cols-7 border-b border-gray-200">
              {days.map(day => {
                const isToday = sameDay(day, today)
                return (
                  <div key={day.toISOString()} className="p-3 text-center border-r border-gray-100 last:border-r-0">
                    <p className="text-xs text-gray-500 uppercase tracking-wide">{DAY_LABELS[day.getDay()]}</p>
                    <p className={`text-lg font-semibold mt-0.5 ${isToday ? 'text-indigo-600' : 'text-gray-800'}`}>
                      {isToday
                        ? <span className="inline-flex w-8 h-8 items-center justify-center rounded-full bg-indigo-600 text-white text-sm">{day.getDate()}</span>
                        : day.getDate()}
                    </p>
                  </div>
                )
              })}
            </div>

            {/* Day columns */}
            <div className="grid grid-cols-7 min-h-64">
              {days.map(day => {
                const ivs = byDay(day)
                const isToday = sameDay(day, today)
                return (
                  <div
                    key={day.toISOString()}
                    className={`p-2 border-r border-gray-100 last:border-r-0 ${isToday ? 'bg-indigo-50/40' : ''}`}
                  >
                    {ivs.length === 0 ? (
                      <div className="h-full flex items-center justify-center">
                        <span className="text-gray-300 text-xs">—</span>
                      </div>
                    ) : (
                      ivs.map(iv => <InterviewCard key={iv.id} iv={iv} />)
                    )}
                  </div>
                )
              })}
            </div>
          </div>

          {/* Legend / upcoming list below */}
          {interviews.length > 0 && (
            <div className="mt-6">
              <h2 className="text-sm font-semibold text-gray-700 mb-3 flex items-center gap-1.5">
                <CalendarIcon className="w-4 h-4 text-indigo-500" />
                All upcoming interviews
              </h2>
              <div className="space-y-2">
                {interviews
                  .slice()
                  .sort((a, b) => a.slotStart.localeCompare(b.slotStart))
                  .map(iv => {
                    const start = new Date(iv.slotStart)
                    return (
                      <div key={iv.id} className="flex items-center gap-4 bg-white rounded-lg border border-gray-200 px-4 py-3 text-sm">
                        <div className="min-w-28 text-gray-500">
                          {start.toLocaleDateString('en-IN', { weekday: 'short', day: 'numeric', month: 'short' })}
                        </div>
                        <div className="min-w-24 text-gray-500">
                          {start.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', hour12: true })}
                        </div>
                        <div className="flex-1">
                          <span className="font-medium text-gray-900">{iv.candidateName}</span>
                          <span className="text-gray-400 mx-2">·</span>
                          <span className="text-gray-500">{iv.requisitionTitle}</span>
                        </div>
                        {iv.meetingLink && (
                          <a
                            href={iv.meetingLink}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="flex items-center gap-1 text-indigo-600 hover:text-indigo-700 font-medium text-xs"
                          >
                            <VideoIcon className="w-3.5 h-3.5" />
                            Join
                          </a>
                        )}
                      </div>
                    )
                  })}
              </div>
            </div>
          )}

          {interviews.length === 0 && (
            <div className="text-center py-16 text-gray-400 text-sm mt-4">
              No confirmed interviews found.
            </div>
          )}
        </>
      )}
    </Layout>
  )
}
