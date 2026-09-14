import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ImportPage, type ImportPageAdapter } from './ImportPage'
import type { SourceExam } from './sourceFormat'

const source: SourceExam = {
  id: 'CLASS-WRITING-01',
  title: 'Class writing draft',
  test_type: 'Academic',
  sections: [
    {
      type: 'Writing',
      duration_seconds: 3600,
      tasks: [
        {
          id: 'task-1',
          task: 1,
          title: 'Task 1',
          minimum_words: 150,
          prompt: 'Describe the chart.',
          image: { url: '/media/existing-chart.png', alt: 'Line chart' },
        },
      ],
    },
  ],
}

function adapter(): ImportPageAdapter {
  return {
    loadDraft: vi.fn().mockResolvedValue({ sourceJson: JSON.stringify(source), revision: 'rev-1' }),
    saveDraft: vi.fn().mockResolvedValue({
      outcome: 'Revised',
      code: source.id,
      questionCount: 1,
      versionNumber: 1,
      examId: 'exam-1',
      examVersionId: 'version-1',
    }),
    createDraft: vi.fn(),
  }
}

afterEach(() => cleanup())

describe('ImportPage shared adapter', () => {
  it('loads and saves an existing draft through the injected adapter', async () => {
    const customAdapter = adapter()

    render(
      <MemoryRouter initialEntries={['/admin/exams/exam-1/versions/version-1/edit']}>
        <Routes>
          <Route
            path="/admin/exams/:examId/versions/:versionId/edit"
            element={<ImportPage adapter={customAdapter} returnPath="/classes/class-1/papers" />}
          />
        </Routes>
      </MemoryRouter>,
    )

    expect((await screen.findByLabelText('Source id') as HTMLInputElement).value).toBe('CLASS-WRITING-01')
    await userEvent.click(screen.getByRole('button', { name: 'Save changes to draft' }))

    await waitFor(() => expect(customAdapter.saveDraft).toHaveBeenCalledTimes(1))
    expect(customAdapter.loadDraft).toHaveBeenCalledWith('exam-1', 'version-1')
    expect(customAdapter.saveDraft).toHaveBeenCalledWith(
      'exam-1',
      'version-1',
      expect.stringContaining('Class writing draft'),
      'rev-1',
    )
  })

  it('keeps media fields as editable URLs without public upload controls when disabled', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/exams/exam-1/versions/version-1/edit']}>
        <Routes>
          <Route
            path="/admin/exams/:examId/versions/:versionId/edit"
            element={<ImportPage adapter={adapter()} mediaUploadsEnabled={false} />}
          />
        </Routes>
      </MemoryRouter>,
    )

    expect((await screen.findByLabelText('Image') as HTMLInputElement).value).toBe('/media/existing-chart.png')
    expect(screen.queryByRole('button', { name: /Upload/i })).toBeNull()
  })
})
