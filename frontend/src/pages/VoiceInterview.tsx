// ── VoiceInterview Page ─────────────────────────────────────────────────────────
// Candidate-facing voice scheduling page — opened from the link in their outreach email.
//
// FLOW:
//   1. Page loads → validates scheduling token (GET /api/public/interview/validate/{token})
//   2. Candidate clicks "Start" → microphone permission → POST /api/public/voice/start/{token}
//      → backend creates Conversation, Claude generates greeting
//   3. Browser speaks the greeting (SpeechSynthesis)
//   4. SpeechRecognition captures candidate speech
//   5. Each utterance → POST /api/public/voice/turn → Claude responds (may call Calendar tools)
//   6. When conversationEnded=true from backend → show confirmation or end screen
//
// BROWSER SUPPORT: Chrome and Edge (full). Firefox (limited). Safari (flag required).
import { useEffect, useState, useRef, useCallback } from 'react'
import { useParams } from 'react-router-dom'
import { outreachApi, voiceApi } from '@/api/client'
import type { ValidateTokenResponse, SlotOption } from '@/types'
import {
  MicIcon, VolumeXIcon, Volume2Icon,
  CalendarCheckIcon, Loader2Icon, BriefcaseIcon, PhoneOffIcon
} from 'lucide-react'

// ── TypeScript: Web Speech API types ─────────────────────────────────────────
interface SpeechRecognitionEvent extends Event {
  results: SpeechRecognitionResultList
  resultIndex: number
}
interface SpeechRecognitionResultList {
  readonly length: number
  [index: number]: SpeechRecognitionResult
}
interface SpeechRecognitionResult {
  readonly length: number
  readonly isFinal: boolean
  [index: number]: SpeechRecognitionAlternative
}
interface SpeechRecognitionAlternative {
  readonly transcript: string
  readonly confidence: number
}
interface SpeechRecognitionInstance extends EventTarget {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult: ((event: SpeechRecognitionEvent) => void) | null
  onerror: ((event: Event) => void) | null
  onend: ((event: Event) => void) | null
  start(): void
  stop(): void
  abort(): void
}
declare global {
  interface Window {
    SpeechRecognition: { new(): SpeechRecognitionInstance }
    webkitSpeechRecognition: { new(): SpeechRecognitionInstance }
  }
}

type ConversationEntry = { role: 'user' | 'assistant'; text: string }
type Lang = 'en' | 'hi'

export default function VoiceInterview() {
  const { token } = useParams<{ token: string }>()

  const [tokenData, setTokenData] = useState<ValidateTokenResponse | null>(null)
  const [loading, setLoading]     = useState(true)
  const [error, setError]         = useState<string | null>(null)
  const [lang, setLang]           = useState<Lang>('en')

  const [conversationId, setConversationId] = useState<number | null>(null)
  const [started, setStarted]               = useState(false)
  const [listening, setListening]           = useState(false)
  const [speaking, setSpeaking]             = useState(false)
  const [thinking, setThinking]             = useState(false)
  const [interimText, setInterimText]       = useState('')
  const [conversation, setConversation]     = useState<ConversationEntry[]>([])

  const [ended, setEnded]             = useState(false)
  const [endReason, setEndReason]     = useState<string | null>(null)
  const [meetingLink, setMeetingLink] = useState<string | null>(null)
  const [scheduledAt, setScheduledAt] = useState<string | null>(null)
  const [pendingSlots, setPendingSlots] = useState<SlotOption[] | null>(null)

  const [speechSupported, setSpeechSupported] = useState(true)

  const recognitionRef     = useRef<SpeechRecognitionInstance | null>(null)
  const conversationEndRef = useRef<HTMLDivElement | null>(null)
  const silenceTimer       = useRef<ReturnType<typeof setTimeout> | null>(null)
  const silenceCount       = useRef(0)

  // ── Token validation ────────────────────────────────────────────────────────

  useEffect(() => {
    if (!token) { setError('No scheduling token found.'); setLoading(false); return }

    outreachApi.validateToken(token)
      .then(data => {
        if (!data.valid) setError(data.reason || 'This scheduling link is invalid or expired.')
        else setTokenData(data)
      })
      .catch(() => setError('This scheduling link is invalid or expired.'))
      .finally(() => setLoading(false))

    const SR = window.SpeechRecognition || window.webkitSpeechRecognition
    if (!SR) setSpeechSupported(false)
  }, [token])

  useEffect(() => {
    conversationEndRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [conversation])

  // ── Speech synthesis ────────────────────────────────────────────────────────

  const speak = useCallback((text: string): Promise<void> => {
    return new Promise(resolve => {
      window.speechSynthesis.cancel()
      const utterance = new SpeechSynthesisUtterance(text)
      utterance.rate  = 1.0
      utterance.pitch = 1.0
      utterance.lang  = lang === 'hi' ? 'hi-IN' : 'en-IN'
      utterance.onend   = () => { setSpeaking(false); resolve() }
      utterance.onerror = () => { setSpeaking(false); resolve() }
      setSpeaking(true)
      window.speechSynthesis.speak(utterance)
    })
  }, [lang])

  // ── Silence timeout ─────────────────────────────────────────────────────────

  const clearSilence = useCallback(() => {
    if (silenceTimer.current) clearTimeout(silenceTimer.current)
  }, [])

  const startSilenceWatch = useCallback(() => {
    clearSilence()
    silenceTimer.current = setTimeout(async () => {
      silenceCount.current += 1
      if (silenceCount.current === 1) {
        const prompt = "Sorry, I didn't catch that. Could you please speak again?"
        setConversation(prev => [...prev, { role: 'assistant', text: prompt }])
        await speak(prompt)
        startSilenceWatch()
      } else {
        const farewell = "I didn't hear a response, so I'll end the call here. Please click the link again when you're ready."
        setConversation(prev => [...prev, { role: 'assistant', text: farewell }])
        await speak(farewell)
        setEnded(true)
        setEndReason('ABANDONED')
      }
    }, 8000)
  }, [speak, clearSilence])

  // ── Speech recognition ──────────────────────────────────────────────────────

  function startListening() {
    const SR = window.SpeechRecognition || window.webkitSpeechRecognition
    if (!SR) return

    const recognition = new SR()
    recognition.lang           = lang === 'hi' ? 'hi-IN' : 'en-IN'
    recognition.continuous     = false
    recognition.interimResults = true

    recognition.onresult = (event: SpeechRecognitionEvent) => {
      let interim = ''
      let final   = ''
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const text = event.results[i][0].transcript
        if (event.results[i].isFinal) final += text
        else interim += text
      }
      setInterimText(interim)
      if (final) {
        clearSilence()
        setInterimText('')
        setListening(false)
        handleUserMessage(final.trim())
      }
    }

    recognition.onerror = () => { setListening(false); setInterimText('') }
    recognition.onend   = () => { setListening(false); setInterimText('') }

    recognitionRef.current = recognition
    recognition.start()
    setListening(true)
    silenceCount.current = 0
    startSilenceWatch()
  }

  function stopListening() {
    recognitionRef.current?.abort()
    recognitionRef.current = null
    setListening(false)
    clearSilence()
  }

  // ── Conversation handlers ───────────────────────────────────────────────────

  async function handleStart() {
    if (!token || thinking) return
    setStarted(true)
    setThinking(true)

    try {
      const result = await voiceApi.start(token, lang)
      setConversationId(result.conversationId)
      setConversation([{ role: 'assistant', text: result.replyText }])
      await speak(result.replyText)
      startListening()
    } catch {
      const msg = "I'm sorry, there was a technical issue. Please refresh and try again."
      setConversation([{ role: 'assistant', text: msg }])
      await speak(msg)
    } finally {
      setThinking(false)
    }
  }

  async function handleUserMessage(text: string) {
    if (!conversationId || thinking) return
    clearSilence()
    if (speaking) window.speechSynthesis.cancel()
    setPendingSlots(null)

    setConversation(prev => [...prev, { role: 'user', text }])
    setThinking(true)

    try {
      const response = await voiceApi.turn(conversationId, text, lang)

      setConversation(prev => [...prev, { role: 'assistant', text: response.replyText }])
      await speak(response.replyText)

      if (response.conversationEnded) {
        setEnded(true)
        setEndReason(response.endReason)
        setMeetingLink(response.meetingLink)
        setScheduledAt(response.scheduledAt)
      } else {
        // Show slot buttons if the agent fetched available slots
        if (response.slots && response.slots.length > 0) {
          setPendingSlots(response.slots)
        } else {
          startListening()
        }
      }
    } catch {
      const errMsg = "I'm sorry, I had a technical issue. Could you repeat that?"
      setConversation(prev => [...prev, { role: 'assistant', text: errMsg }])
      await speak(errMsg)
      startListening()
    } finally {
      setThinking(false)
    }
  }

  function handleSlotSelect(slot: SlotOption) {
    setPendingSlots(null)
    const text = `I'd like to book the slot: ${slot.label} [slot_start: "${slot.slotStart}", slot_end: "${slot.slotEnd}"]`
    handleUserMessage(text)
  }

  function handleEndCall() {
    stopListening()
    window.speechSynthesis.cancel()
    setEnded(true)
    setEndReason('ABANDONED')
  }

  // ── Render ──────────────────────────────────────────────────────────────────

  if (loading) return (
    <div className="min-h-screen bg-gradient-to-br from-violet-700 to-violet-950 flex items-center justify-center">
      <Loader2Icon className="w-10 h-10 text-white animate-spin" />
    </div>
  )

  if (error || !tokenData) return (
    <div className="min-h-screen bg-gray-50 flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-md max-w-md w-full p-8 text-center">
        <div className="w-14 h-14 bg-red-100 rounded-full flex items-center justify-center mx-auto mb-4">
          <PhoneOffIcon className="w-7 h-7 text-red-500" />
        </div>
        <h2 className="text-xl font-bold text-gray-900 mb-2">Link Expired</h2>
        <p className="text-gray-500">{error || 'This scheduling link is invalid or expired.'}</p>
        <p className="text-gray-400 text-sm mt-3">Please contact your recruiter for a new link.</p>
      </div>
    </div>
  )

  // Interview scheduled — confirmation screen
  if (ended && endReason === 'SCHEDULED') return (
    <div className="min-h-screen bg-gradient-to-br from-violet-700 to-violet-950 flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-xl max-w-md w-full p-8 text-center">
        <div className="w-16 h-16 bg-green-100 rounded-full flex items-center justify-center mx-auto mb-4">
          <CalendarCheckIcon className="w-8 h-8 text-green-600" />
        </div>
        <h1 className="text-2xl font-bold text-gray-900 mb-2">Interview Scheduled!</h1>
        {scheduledAt && (
          <p className="text-gray-600 mb-3">
            Confirmed for{' '}
            <strong>{new Date(scheduledAt).toLocaleString('en-IN', {
              weekday: 'long', year: 'numeric', month: 'long',
              day: 'numeric', hour: '2-digit', minute: '2-digit',
              timeZone: 'Asia/Kolkata'
            })} IST</strong>
          </p>
        )}
        <p className="text-gray-400 text-sm mb-6">A calendar invite has been sent to your email.</p>
        {meetingLink && (
          <a
            href={meetingLink}
            target="_blank" rel="noopener noreferrer"
            className="inline-flex items-center justify-center gap-2 bg-violet-600 hover:bg-violet-700 text-white font-medium py-3 px-6 rounded-xl transition-colors w-full"
          >
            Join Google Meet
          </a>
        )}
      </div>
    </div>
  )

  // Declined or abandoned end screen
  if (ended) return (
    <div className="min-h-screen bg-gray-50 flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-md max-w-md w-full p-8 text-center">
        <div className="w-14 h-14 bg-gray-100 rounded-full flex items-center justify-center mx-auto mb-4">
          <PhoneOffIcon className="w-7 h-7 text-gray-400" />
        </div>
        <h2 className="text-xl font-bold text-gray-900 mb-2">Call Ended</h2>
        <p className="text-gray-500">
          {endReason === 'DECLINED'
            ? "Thanks for letting us know. The recruiter will be in touch."
            : "The session has ended. Please click the scheduling link again when you're ready."}
        </p>
      </div>
    </div>
  )

  // Pre-start welcome screen
  if (!started) return (
    <div className="min-h-screen bg-gradient-to-br from-violet-700 to-violet-950 flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-xl max-w-md w-full p-8 text-center">
        <div className="w-14 h-14 bg-violet-600 rounded-2xl flex items-center justify-center mx-auto mb-5">
          <BriefcaseIcon className="w-7 h-7 text-white" />
        </div>
        <h1 className="text-2xl font-bold text-gray-900 mb-1">
          Welcome, {tokenData.candidateName}!
        </h1>
        <p className="text-gray-500 mb-1">
          Scheduling your interview for{' '}
          <strong>{tokenData.jobTitle}</strong>.
        </p>
        <div className="rounded-lg bg-amber-50 border border-amber-200 px-4 py-3 my-4 text-sm text-amber-700 text-left">
          <strong>AI Disclosure:</strong> You will be speaking with ArshezAI, an
          AI assistant — not a human. The conversation is used only to schedule
          your interview.
        </div>

        {/* Language toggle */}
        <div className="flex items-center justify-center gap-2 my-3">
          <span className="text-xs text-gray-400">Language:</span>
          <button
            onClick={() => setLang('en')}
            className={`text-xs px-3 py-1 rounded-full border transition-colors ${
              lang === 'en' ? 'bg-violet-600 text-white border-violet-600' : 'border-gray-200 text-gray-500 hover:border-violet-400'
            }`}
          >
            English
          </button>
          <button
            onClick={() => setLang('hi')}
            className={`text-xs px-3 py-1 rounded-full border transition-colors ${
              lang === 'hi' ? 'bg-violet-600 text-white border-violet-600' : 'border-gray-200 text-gray-500 hover:border-violet-400'
            }`}
          >
            हिंदी
          </button>
        </div>

        {!speechSupported && (
          <div className="rounded-lg bg-red-50 border border-red-200 px-4 py-3 mb-4 text-sm text-red-700">
            ⚠ Your browser doesn't support voice input. Please use{' '}
            <strong>Google Chrome</strong>.
          </div>
        )}

        <button
          onClick={handleStart}
          disabled={thinking}
          className="inline-flex items-center justify-center gap-2 bg-violet-600 hover:bg-violet-700 disabled:opacity-50 text-white font-medium py-3 px-6 rounded-xl transition-colors w-full"
        >
          {thinking
            ? <><Loader2Icon className="w-4 h-4 animate-spin" /> Connecting…</>
            : <><MicIcon className="w-5 h-5" /> Start Scheduling</>}
        </button>
        <p className="text-xs text-gray-400 mt-3">
          Microphone access will be requested when you start.
        </p>
      </div>
    </div>
  )

  // Active voice conversation screen
  return (
    <div className="min-h-screen bg-gradient-to-br from-violet-700 to-violet-950 flex flex-col">
      {/* Header */}
      <div className="px-6 py-4 flex items-center gap-3 border-b border-white/20">
        <div className="w-8 h-8 bg-white/20 rounded-lg flex items-center justify-center">
          <BriefcaseIcon className="w-4 h-4 text-white" />
        </div>
        <div>
          <p className="text-white font-semibold text-sm">ArshezAI</p>
          <p className="text-violet-300 text-xs">{tokenData.jobTitle}</p>
        </div>
        {speaking && (
          <div className="ml-4 flex items-center gap-1 text-violet-300 text-xs">
            <Volume2Icon className="w-3 h-3 animate-pulse" />
            Speaking…
          </div>
        )}
        <button
          onClick={handleEndCall}
          className="ml-auto flex items-center gap-1 text-red-300 hover:text-red-200 text-xs transition-colors"
        >
          <PhoneOffIcon className="w-3 h-3" />
          End call
        </button>
      </div>

      {/* Transcript */}
      <div className="flex-1 overflow-y-auto p-4 space-y-3">
        {conversation.map((entry, i) => (
          <div key={i} className={`flex ${entry.role === 'user' ? 'justify-end' : 'justify-start'}`}>
            <div className={`max-w-[80%] rounded-2xl px-4 py-3 text-sm ${
              entry.role === 'user'
                ? 'bg-white text-gray-900'
                : 'bg-white/20 text-white'
            }`}>
              {entry.text}
            </div>
          </div>
        ))}

        {thinking && (
          <div className="flex justify-start">
            <div className="bg-white/20 text-white rounded-2xl px-4 py-3 text-sm flex items-center gap-2">
              <Loader2Icon className="w-3 h-3 animate-spin" />
              ArshezAI is thinking…
            </div>
          </div>
        )}

        <div ref={conversationEndRef} />
      </div>

      {/* Interim transcript */}
      {listening && interimText && (
        <div className="px-6 py-2 text-center">
          <p className="text-violet-300 text-sm italic">"{interimText}"</p>
        </div>
      )}

      {/* Clickable slot buttons — shown when get_available_slots was called */}
      {pendingSlots && pendingSlots.length > 0 && !thinking && (
        <div className="px-4 pb-2">
          <p className="text-violet-300 text-xs text-center mb-2">Select a time slot:</p>
          <div className="flex flex-col gap-2">
            {pendingSlots.map((slot, i) => (
              <button
                key={i}
                onClick={() => handleSlotSelect(slot)}
                className="w-full bg-white/20 hover:bg-white/30 border border-white/30 text-white text-sm font-medium py-2.5 px-4 rounded-xl transition-colors text-left"
              >
                {slot.label}
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Mic controls */}
      <div className="p-6 flex flex-col items-center gap-3">
        <button
          onClick={listening ? stopListening : startListening}
          disabled={thinking || speaking}
          className={`w-20 h-20 rounded-full flex items-center justify-center transition-all shadow-lg ${
            listening
              ? 'bg-red-500 hover:bg-red-600 scale-110 shadow-red-500/40'
              : 'bg-white hover:bg-gray-100'
          } disabled:opacity-50 disabled:cursor-not-allowed`}
        >
          <MicIcon className={`w-8 h-8 ${listening ? 'text-white animate-pulse' : 'text-violet-600'}`} />
        </button>

        <p className="text-violet-300 text-xs text-center">
          {listening ? 'Listening… tap to stop'
            : thinking || speaking ? 'Please wait…'
            : 'Tap the microphone to speak'}
        </p>

        <button
          onClick={() => window.speechSynthesis.cancel()}
          className="text-violet-300 hover:text-white text-xs flex items-center gap-1 transition-colors"
        >
          <VolumeXIcon className="w-3 h-3" />
          Skip audio
        </button>
      </div>
    </div>
  )
}
