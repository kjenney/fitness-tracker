import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, within, cleanup } from '@testing-library/react'
import { RoutinesTab } from './App.jsx'
import { api } from './api.js'

vi.mock('./api.js', () => ({
  api: {
    exercises: vi.fn(),
    routines: {
      list: vi.fn(),
      create: vi.fn(),
      update: vi.fn(),
      remove: vi.fn(),
      populate: vi.fn(),
    },
  },
  todayStr: () => '2026-12-20',
  fmtDate: (iso) => iso,
}))

const EXERCISES = [
  { id: 1, name: 'Barbell Squat' },
  { id: 2, name: 'Flat Bench Press' },
]

beforeEach(() => {
  vi.clearAllMocks()
  api.exercises.mockResolvedValue(EXERCISES)
  api.routines.list.mockResolvedValue([])
  api.routines.create.mockResolvedValue({ id: 10 })
})

afterEach(cleanup)

async function renderTab() {
  const utils = render(<RoutinesTab />)
  // Wait for the exercise library to load into state.
  await waitFor(() => expect(api.exercises).toHaveBeenCalled())
  return utils
}

const modalSelect = (container) => container.querySelector('.modal select')

async function openModalAndPick(container, value) {
  fireEvent.click(screen.getByRole('button', { name: 'Add Exercise' }))
  const select = modalSelect(container)
  // Wait until the library has rendered as options in the modal.
  await waitFor(() =>
    expect(select.querySelectorAll('option')).toHaveLength(EXERCISES.length + 1)
  )
  // A real <select> hands the handler a string — reproduce that exactly.
  fireEvent.change(select, { target: { value } })
}

describe('Routines tab — Add Exercise', () => {
  it('adds a row with weight/reps/sets/notes fields when an exercise is selected', async () => {
    const { container } = await renderTab()
    await openModalAndPick(container, '1')

    const row = container.querySelector('.routine-exercise-row')
    expect(row).toBeTruthy()
    expect(within(row).getByRole('combobox').value).toBe('1')
    expect(within(row).getByPlaceholderText('Weight (lb)')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Reps')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Sets')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Notes')).toBeTruthy()
  })

  it('does not add the same exercise twice', async () => {
    const { container } = await renderTab()
    await openModalAndPick(container, '1')
    await openModalAndPick(container, '1')
    expect(container.querySelectorAll('.routine-exercise-row')).toHaveLength(1)
  })

  it('submits the selected exercise with its numeric id and entered defaults', async () => {
    const { container } = await renderTab()
    await openModalAndPick(container, '2')

    const row = container.querySelector('.routine-exercise-row')
    fireEvent.change(within(row).getByPlaceholderText('Weight (lb)'), { target: { value: '135' } })
    fireEvent.change(within(row).getByPlaceholderText('Reps'), { target: { value: '5' } })
    fireEvent.change(within(row).getByPlaceholderText('Sets'), { target: { value: '3' } })

    fireEvent.change(screen.getByPlaceholderText('Routine name'), { target: { value: 'Push Day' } })
    fireEvent.submit(container.querySelector('form.form'))

    await waitFor(() => expect(api.routines.create).toHaveBeenCalled())
    const payload = api.routines.create.mock.calls[0][0]
    expect(payload.name).toBe('Push Day')
    expect(payload.exercises).toHaveLength(1)
    expect(payload.exercises[0].exercise).toBe(2) // numeric id, not the string "2"
    expect(payload.exercises[0].weight).toBe(135)
    expect(payload.exercises[0].reps).toBe(5)
    expect(payload.exercises[0].sets).toBe(3)
  })
})