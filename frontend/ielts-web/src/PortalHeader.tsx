type Props = {
  active: 'library' | 'classes'
  showResults?: boolean
}

/** Shared entry navigation; timed exam chrome remains separate. */
export function PortalHeader({ active, showResults = false }: Props) {
  return (
    <header className="library-header">
      <div className="library-brand">
        <span className="brand-mark" aria-hidden="true">I</span>
        <div>
          <strong>IELTS Simulation</strong>
          <span>Academic practice</span>
        </div>
      </div>
      <div className="library-header-actions">
        <nav className="library-quick-links" aria-label="Your practice">
          <a href="/" aria-current={active === 'library' ? 'page' : undefined}>Practice library</a>
          <a href="/classes" aria-current={active === 'classes' ? 'page' : undefined}>My classes</a>
          {showResults && <a href={active === 'library' ? '#my-attempts' : '/#my-attempts'}>My results</a>}
        </nav>
      </div>
    </header>
  )
}
