import { useEffect, useMemo, useState } from 'react'

type ExamSummary = {
  examId: string
  code: string
  name: string
  examVersionId: string
  versionNumber: number
}

type Question = {
  id: string
  number: number
  type: string
  definitionJson: string
}

type Group = {
  id: string
  title: string
  instructions: string
  contentJson: string
  questions: Question[]
}

type Section = {
  id: string
  type: string
  durationSeconds: number
  parts: { id: string; title: string; questionGroups: Group[] }[]
}

type Attempt = {
  attemptId: string
  candidateName?: string
  status: string
  serverNowUtc: string
  targetEndAtUtc?: string
  answers: Record<string, string>
  snapshot: { examName: string; sections: Section[] }
}

const attemptStorageKey = 'ielts-prototype-attempt-id'

function parseDefinition(json: string): { prompt?: string; options?: string[]; task?: number; minimumWords?: number } {
  try {
    return JSON.parse(json) as { prompt?: string; options?: string[]; task?: number; minimumWords?: number }
  } catch {
    return {}
  }
}

function App() {
  const [exams, setExams] = useState<ExamSummary[]>([])
  const [attempt, setAttempt] = useState<Attempt | null>(null)
  const [candidateName, setCandidateName] = useState('')
  const [selectedQuestion, setSelectedQuestion] = useState(0)
  const [answers, setAnswers] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('Ready')
  const [now, setNow] = useState(0)
  const [sequence, setSequence] = useState(0)

  const api = import.meta.env.VITE_API_URL ?? ''
  const questions = useMemo(
    () => attempt?.snapshot.sections.flatMap((section) => section.parts.flatMap((part) => part.questionGroups.flatMap((group) => group.questions))) ?? [],
    [attempt],
  )
  const currentQuestion = questions[selectedQuestion]
  const definition = currentQuestion ? parseDefinition(currentQuestion.definitionJson) : {}
  const secondsLeft = attempt?.targetEndAtUtc ? Math.max(0, Math.ceil((Date.parse(attempt.targetEndAtUtc) - now) / 1000)) : 0

  useEffect(() => {
    void fetch(`${api}/api/catalog/exams`).then((response) => response.json()).then(setExams).catch(() => setMessage('API unavailable'))
    const savedAttemptId = localStorage.getItem(attemptStorageKey)
    if (savedAttemptId) {
      void fetch(`${api}/api/attempts/${savedAttemptId}`).then(async (response) => {
        if (!response.ok) {
          localStorage.removeItem(attemptStorageKey)
          return
        }
        const loaded = await response.json() as Attempt
        setAttempt(loaded)
        setAnswers(loaded.answers)
        setNow(Date.parse(loaded.serverNowUtc))
      }).catch(() => setMessage('Could not resume the attempt'))
    }
  }, [api])

  useEffect(() => {
    const interval = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(interval)
  }, [])

  useEffect(() => {
    if (!attempt || attempt.status !== 'InProgress' || sequence === 0) return
    const timer = window.setTimeout(() => {
      setMessage('Saving...')
      void fetch(`${api}/api/attempts/${attempt.attemptId}/answers/batch`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sequence, answers }),
      }).then((response) => setMessage(response.ok ? 'Saved' : 'Save rejected')).catch(() => setMessage('Offline'))
    }, 700)
    return () => window.clearTimeout(timer)
  }, [answers, api, attempt, sequence])

  function updateAnswer(questionId: string, value: string) {
    setAnswers((current) => ({ ...current, [questionId]: value }))
    setSequence((current) => current + 1)
  }

  async function startExam(exam: ExamSummary) {
    setBusy(true)
    setMessage('Creating attempt...')
    try {
      const createResponse = await fetch(`${api}/api/attempts`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ examId: exam.examId, examVersionId: exam.examVersionId, candidateName: candidateName || null }),
      })
      const created = await createResponse.json() as Attempt
      localStorage.setItem(attemptStorageKey, created.attemptId)
      const startResponse = await fetch(`${api}/api/attempts/${created.attemptId}/start`, { method: 'POST' })
      const started = await startResponse.json() as Attempt
      setAttempt(started)
      setAnswers(started.answers)
      setNow(Date.parse(started.serverNowUtc))
      setMessage('Autosave is ready')
    } catch {
      setMessage('Could not start the exam')
    } finally {
      setBusy(false)
    }
  }

  if (!attempt) {
    return (
      <main className="min-h-screen bg-[#e9e5dc] text-[#1f2928]">
        <header className="border-b border-[#1f2928]/20 bg-[#f5f2eb] px-6 py-5">
          <p className="text-xs font-bold uppercase tracking-[0.28em] text-[#bd4b35]">IELTS Simulation / Practice</p>
          <h1 className="mt-2 text-3xl font-semibold tracking-tight">A focused test room for better preparation.</h1>
        </header>
        <section className="mx-auto max-w-5xl px-6 py-14">
          <div className="max-w-2xl">
            <p className="text-sm font-semibold uppercase tracking-[0.18em] text-[#66706c]">Academic format</p>
            <h2 className="mt-4 text-5xl font-semibold leading-[0.98]">Start with a quiet, timed attempt.</h2>
            <p className="mt-6 text-lg leading-8 text-[#66706c]">This is a practice simulation. It is not an official IELTS test or official score.</p>
            <label className="mt-8 block max-w-md text-sm font-semibold">
              Candidate display name <span className="font-normal text-[#66706c]">(optional)</span>
              <input value={candidateName} onChange={(event) => setCandidateName(event.target.value)} className="mt-2 w-full border border-[#1f2928]/30 bg-[#f5f2eb] px-4 py-3 outline-none focus:border-[#bd4b35]" placeholder="Your name" />
            </label>
          </div>
          <div className="mt-14 grid gap-4 md:grid-cols-2">
            {exams.map((exam) => (
              <article key={exam.examVersionId} className="border border-[#1f2928]/25 bg-[#f5f2eb] p-6">
                <p className="text-xs font-bold uppercase tracking-[0.18em] text-[#66706c]">Version {exam.versionNumber}</p>
                <h3 className="mt-3 text-2xl font-semibold">{exam.name}</h3>
                <p className="mt-2 text-sm text-[#66706c]">Listening · Reading · Writing</p>
                <button disabled={busy} onClick={() => void startExam(exam)} className="mt-7 bg-[#1f2928] px-5 py-3 text-sm font-bold text-[#f5f2eb] hover:bg-[#bd4b35] disabled:opacity-50">{busy ? 'Preparing...' : 'Start practice test'}</button>
              </article>
            ))}
          </div>
          <p className="mt-6 text-sm text-[#66706c]" role="status">{message}</p>
        </section>
      </main>
    )
  }

  return (
    <main className="min-h-screen bg-[#e9e5dc] text-[#1f2928]">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-[#1f2928]/20 bg-[#f5f2eb] px-5 py-4">
        <div><p className="text-xs font-bold uppercase tracking-[0.2em] text-[#bd4b35]">Practice room</p><h1 className="text-xl font-semibold">{attempt.snapshot.examName}</h1></div>
        <div className="flex items-center gap-5 text-sm"><span role="status">● {message}</span><strong className={secondsLeft < 600 ? 'text-[#bd4b35]' : ''}>Time left {Math.floor(secondsLeft / 60)}:{String(secondsLeft % 60).padStart(2, '0')}</strong><button onClick={() => { localStorage.removeItem(attemptStorageKey); setAttempt(null) }} className="border border-[#1f2928]/30 px-3 py-2 font-semibold">Exit</button></div>
      </header>
      <div className="grid min-h-[calc(100vh-81px)] lg:grid-cols-[1fr_1fr]">
        <section className="overflow-y-auto border-r border-[#1f2928]/20 p-6 lg:h-[calc(100vh-81px)]">
          <p className="text-sm font-bold uppercase tracking-[0.16em] text-[#66706c]">{attempt.snapshot.sections[0]?.type ?? 'Section'}</p>
          <h2 className="mt-3 text-3xl font-semibold">Read the instructions carefully.</h2>
          <p className="mt-5 max-w-xl leading-8 text-[#66706c]">Use the question navigator to move through this seeded practice content. Your attempt is tied to an immutable exam snapshot.</p>
          <div className="mt-10 space-y-5">{attempt.snapshot.sections.map((section) => section.parts.map((part) => part.questionGroups.map((group) => <article key={group.id} className="border-l-2 border-[#bd4b35] pl-5"><h3 className="font-semibold">{group.title}</h3><p className="mt-2 text-sm leading-7 text-[#66706c]">{group.instructions}</p><pre className="mt-3 whitespace-pre-wrap font-sans text-sm text-[#1f2928]">{group.contentJson}</pre></article>)))}</div>
        </section>
        <section className="flex flex-col p-6 lg:h-[calc(100vh-81px)]">
          <div className="min-h-0 flex-1 overflow-y-auto">
            {currentQuestion && <article className="max-w-xl"><p className="text-sm font-bold uppercase tracking-[0.16em] text-[#66706c]">Question {currentQuestion.number}</p><h2 className="mt-4 text-2xl font-semibold">{definition.prompt ?? 'Answer the question'}</h2>{definition.options ? <div className="mt-7 space-y-3">{definition.options.map((option) => <label key={option} className="flex cursor-pointer items-center gap-3 border border-[#1f2928]/20 bg-[#f5f2eb] p-4"><input type="radio" name={currentQuestion.id} checked={answers[currentQuestion.id] === option} onChange={() => updateAnswer(currentQuestion.id, option)} />{option}</label>)}</div> : <textarea value={answers[currentQuestion.id] ?? ''} onChange={(event) => updateAnswer(currentQuestion.id, event.target.value)} className="mt-7 min-h-32 w-full border border-[#1f2928]/30 bg-[#f5f2eb] p-4 outline-none focus:border-[#bd4b35]" spellCheck={false} autoCorrect="off" autoCapitalize="off" placeholder="Type your answer" />}</article>}
          </div>
          <nav className="mt-6 border-t border-[#1f2928]/20 pt-5"><div className="flex flex-wrap gap-2">{questions.map((question, index) => <button key={question.id} onClick={() => setSelectedQuestion(index)} aria-label={`Question ${question.number}`} className={`h-10 w-10 border text-sm font-bold ${index === selectedQuestion ? 'border-[#bd4b35] bg-[#bd4b35] text-white' : 'border-[#1f2928]/30 bg-[#f5f2eb]'}`}>{question.number}</button>)}</div><div className="mt-5 flex justify-between"><button disabled={selectedQuestion === 0} onClick={() => setSelectedQuestion(selectedQuestion - 1)} className="border border-[#1f2928]/30 px-4 py-2 disabled:opacity-40">Previous</button><button disabled={selectedQuestion === questions.length - 1} onClick={() => setSelectedQuestion(selectedQuestion + 1)} className="bg-[#1f2928] px-4 py-2 text-[#f5f2eb] disabled:opacity-40">Next</button></div></nav>
        </section>
      </div>
    </main>
  )
}

export default App
