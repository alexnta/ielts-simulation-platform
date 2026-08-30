import { useRef, useState } from 'react'
import { Upload } from 'lucide-react'
import { AdminUnauthorizedError, adminFetch } from './api'

type Stored = { outcome: string; url: string; fileName: string; bytes: number }

/**
 * A file picker beside a media URL box.
 *
 * <p>The box stays editable: an exam may point at a file that is already on the
 * server, and typing that path has to keep working. Uploading simply fills it
 * in, which is the step that used to require shell access to the host.
 */
export function MediaUploadField({ value, onChange, id, label, placeholder, hint }: {
  value: string
  onChange: (url: string) => void
  id: string
  label: string
  placeholder?: string
  hint?: string
}) {
  const input = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [uploaded, setUploaded] = useState('')

  async function upload(file: File) {
    setBusy(true)
    setError('')
    setUploaded('')
    try {
      const form = new FormData()
      form.append('file', file)
      // adminFetch leaves the Content-Type alone for a FormData body, so the
      // browser sets the multipart boundary itself.
      const response = await adminFetch('/api/admin/media', { method: 'POST', body: form })
      const body = await response.json() as Stored & { error?: string }
      if (!response.ok) { setError(body.error ?? `Upload failed (${response.status}).`); return }
      onChange(body.url)
      setUploaded(`${body.fileName} · ${(body.bytes / 1024).toFixed(0)} KB`)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { setError('Your session expired. Sign in again.'); return }
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
      if (input.current) input.current.value = ''
    }
  }

  return (
    <div className="admin-field">
      <label htmlFor={id}>{label}</label>
      <div className="admin-media-row">
        <input
          id={id}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          placeholder={placeholder}
        />
        <button type="button" onClick={() => input.current?.click()} disabled={busy}>
          <Upload size={14} aria-hidden="true" />{busy ? 'Uploading...' : 'Upload'}
        </button>
      </div>
      <input
        ref={input}
        type="file"
        className="sr-only"
        accept=".mp3,.m4a,.ogg,.wav,.png,.jpg,.jpeg,.webp"
        onChange={(event) => { const file = event.target.files?.[0]; if (file) void upload(file) }}
      />
      {uploaded && <p className="admin-success" role="status">Uploaded {uploaded}</p>}
      {error && <p className="admin-error" role="alert">{error}</p>}
      {hint && !uploaded && !error && <p className="admin-hint">{hint}</p>}
    </div>
  )
}
