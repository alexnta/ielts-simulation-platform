import type { ExamImageMeta } from './examTypes'

/**
 * Renders a candidate-facing figure: a Writing Task 1 chart, a Listening map, or a
 * Reading diagram. The catalog only ever stores a URL and alt text, so nothing here
 * interprets markup. A missing URL renders nothing rather than a broken image.
 */
export function ExamImage({ image, className }: { image?: ExamImageMeta; className?: string }) {
  if (!image?.url) return null
  const alt = image.alt?.trim() || 'Exam figure'
  return (
    <figure className={className ? `exam-figure ${className}` : 'exam-figure'}>
      <img src={image.url} alt={alt} loading="lazy" />
      <figcaption>{alt}</figcaption>
    </figure>
  )
}
