function App() {
  return (
    <main className="min-h-screen bg-slate-950 px-6 py-16 text-slate-100">
      <section className="mx-auto max-w-3xl border border-slate-700 bg-slate-900 p-8">
        <p className="text-xs font-semibold uppercase tracking-[0.24em] text-cyan-300">IELTS Simulation Platform</p>
        <h1 className="mt-4 text-4xl font-semibold tracking-tight">Platform baseline is ready.</h1>
        <p className="mt-4 max-w-2xl text-slate-300">React SPA, one API host, bounded backend modules, and local infrastructure are ready for Phase 1 implementation.</p>
        <dl className="mt-8 grid gap-px bg-slate-700 sm:grid-cols-2">
          <div className="bg-slate-900 p-4"><dt className="text-sm text-slate-400">Frontend</dt><dd className="mt-1 font-medium">React 19 + Vite + Tailwind</dd></div>
          <div className="bg-slate-900 p-4"><dt className="text-sm text-slate-400">Backend</dt><dd className="mt-1 font-medium">.NET 10 modular monolith</dd></div>
        </dl>
      </section>
    </main>
  )
}

export default App
