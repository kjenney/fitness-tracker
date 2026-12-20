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
  { id: 3, name: 'Exercise Band Curl' },
]

// Shape GET /api/routines/ returns for a saved routine.
const SAVED_ROUTINE = {
  id: 7,
  name: 'Push Day',
  exercises: [
    { id: 31, exercise: 2, exercise_name: 'Flat Bench Press', weight: 135, reps: 5, sets: 3, notes: 'belt' },
  ],
}

// A routine that lists the same exercise twice on purpose (e.g. band curls
// at two default weights). Saving it must not be rejected.
const ARM_DAY = {
  id: 9,
  name: 'Arm Day',
  exercises: [
    { id: 51, exercise: 3, exercise_name: 'Exercise Band Curl', weight: 30, reps: 12, sets: 3, notes: '' },
    { id: 52, exercise: 3, exercise_name: 'Exercise Band Curl', weight: 40, reps: 10, sets: 3, notes: '' },
  ],
}

beforeEach(() => {
  vi.clearAllMocks()
  api.exercises.mockResolvedValue(EXERCISES)
  api.routines.list.mockResolvedValue([])
  api.routines.create.mockResolvedValue({ id: 10 })
  api.routines.update.mockResolvedValue(SAVED_ROUTINE)
})

afterEach(cleanup)

async function renderTab() {
  const utils = render(<RoutinesTab />)
  // Wait for the exercise library to load into state.
  await waitFor(() => expect(api.exercises).toHaveBeenCalled())
  return utils
}

const rowsOf = (container) => [...container.querySelectorAll('.routine-exercise-row')]
const addExercise = () => fireEvent.click(screen.getByRole('button', { name: 'Add Exercise' }))

describe('Routines tab — Add Exercise (inline rows)', () => {
  it('adds an empty inline row with the same fields as existing rows', async () => {
    const { container } = await renderTab()
    expect(rowsOf(container)).toHaveLength(0)

    addExercise()

    const row = rowsOf(container)[0]
    expect(row).toBeTruthy()
    // Same controls a saved-routine row has — filled in place, no modal.
    expect(within(row).getByRole('combobox').value).toBe('')
    expect(within(row).getByPlaceholderText('Weight (lb)')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Reps')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Sets')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Notes')).toBeTruthy()
    expect(within(row).getByPlaceholderText('Sets').value).toBe('1')
    expect(container.querySelector('.modal')).toBeNull()
  })

  it('adds one row per click', async () => {
    const { container } = await renderTab()
    addExercise()
    addExercise()
    expect(rowsOf(container)).toHaveLength(2)
  })

  it('fills the row inline and submits numeric ids and entered defaults', async () => {
    const { container } = await renderTab()
    addExercise()
    const row = rowsOf(container)[0]

    // A real <select> hands the handler a string — reproduce that exactly.
    fireEvent.change(within(row).getByRole('combobox'), { target: { value: '2' } })
    fireEvent.change(within(row).getByPlaceholderText('Weight (lb)'), { target: { value: '135' } })
    fireEvent.change(within(row).getByPlaceholderText('Reps'), { target: { value: '5' } })
    fireEvent.change(within(row).getByPlaceholderText('Sets'), { target: { value: '3' } })
    fireEvent.change(screen.getByPlaceholderText('Routine name'), { target: { value: 'Push Day' } })
    fireEvent.submit(container.querySelector('form.form'))

    await waitFor(() => expect(api.routines.create).toHaveBeenCalled())
    const payload = api.routines.create.mock.calls[0][0]
    expect(payload.name).toBe('Push Day')
    expect(payload.exercises).toHaveLength(1)
    expect(payload.exercises[0]).toEqual({
      id: null,
      exercise: 2, // numeric id, not the string "2"
      weight: 135,
      reps: 5,
      sets: 3,
      notes: '',
    })
  })

  it('removes a row with its × button', async () => {
    const { container } = await renderTab()
    addExercise()
    addExercise()
    fireEvent.click(within(rowsOf(container)[0]).getByRole('button', { name: '×' }))
    expect(rowsOf(container)).toHaveLength(1)
  })

  it('blocks submit while a row has no exercise selected', async () => {
    const { container } = await renderTab()
    addExercise()
    fireEvent.change(screen.getByPlaceholderText('Routine name'), { target: { value: 'Push Day' } })
    fireEvent.submit(container.querySelector('form.form'))
    await waitFor(() => expect(screen.getByText(/pick an exercise for every row/i)).toBeTruthy())
    expect(api.routines.create).not.toHaveBeenCalled()
  })

  it('allows the same exercise in two rows (e.g. band work at two weights)', async () => {
    const { container } = await renderTab()
    addExercise()
    addExercise()
    const [first, second] = rowsOf(container)
    fireEvent.change(within(first).getByRole('combobox'), { target: { value: '3' } })
    fireEvent.change(within(first).getByPlaceholderText('Weight (lb)'), { target: { value: '30' } })
    fireEvent.change(within(second).getByRole('combobox'), { target: { value: '3' } })
    fireEvent.change(within(second).getByPlaceholderText('Weight (lb)'), { target: { value: '40' } })
    fireEvent.change(screen.getByPlaceholderText('Routine name'), { target: { value: 'Arm Day' } })
    fireEvent.submit(container.querySelector('form.form'))

    await waitFor(() => expect(api.routines.create).toHaveBeenCalled())
    const payload = api.routines.create.mock.calls[0][0]
    expect(payload.exercises).toHaveLength(2)
    expect(payload.exercises.map(e => e.exercise)).toEqual([3, 3])
    expect(payload.exercises.map(e => e.weight)).toEqual([30, 40])
    expect(screen.queryByText(/listed twice/)).toBeNull()
  })
})

describe('Routines tab — Edit Routine', () => {
  async function openEdit(container) {
    await waitFor(() => expect(screen.getByRole('button', { name: 'Edit' })).toBeTruthy())
    fireEvent.click(screen.getByRole('button', { name: 'Edit' }))
    await waitFor(() => expect(rowsOf(container)).toHaveLength(1))
  }

  it('loads a saved routine into inline rows with its values', async () => {
    api.routines.list.mockResolvedValue([SAVED_ROUTINE])
    const { container } = await renderTab()
    await openEdit(container)

    const row = rowsOf(container)[0]
    expect(screen.getByPlaceholderText('Routine name').value).toBe('Push Day')
    expect(within(row).getByRole('combobox').value).toBe('2')
    expect(within(row).getByPlaceholderText('Weight (lb)').value).toBe('135')
    expect(within(row).getByPlaceholderText('Reps').value).toBe('5')
    expect(within(row).getByPlaceholderText('Sets').value).toBe('3')
    expect(within(row).getByPlaceholderText('Notes').value).toBe('belt')
    expect(screen.getByRole('button', { name: 'Save Routine' })).toBeTruthy()
  })

  it('saves edits: the existing row keeps its id, a new inline row gets a null id', async () => {
    api.routines.list.mockResolvedValue([SAVED_ROUTINE])
    const { container } = await renderTab()
    await openEdit(container)

    fireEvent.change(within(rowsOf(container)[0]).getByPlaceholderText('Weight (lb)'), { target: { value: '185' } })
    addExercise()
    fireEvent.change(within(rowsOf(container)[1]).getByRole('combobox'), { target: { value: '1' } })

    fireEvent.submit(container.querySelector('form.form'))

    await waitFor(() => expect(api.routines.update).toHaveBeenCalled())
    const [id, payload] = api.routines.update.mock.calls[0]
    expect(id).toBe(7)
    expect(payload.name).toBe('Push Day')
    expect(payload.exercises).toEqual([
      { id: 31, exercise: 2, weight: 185, reps: 5, sets: 3, notes: 'belt' },
      { id: null, exercise: 1, weight: null, reps: null, sets: 1, notes: '' },
    ])
  })

  it('saves a removed row away', async () => {
    api.routines.list.mockResolvedValue([SAVED_ROUTINE])
    const { container } = await renderTab()
    await openEdit(container)

    fireEvent.click(within(rowsOf(container)[0]).getByRole('button', { name: '×' }))
    fireEvent.submit(container.querySelector('form.form'))

    await waitFor(() => expect(api.routines.update).toHaveBeenCalled())
    expect(api.routines.update.mock.calls[0][1].exercises).toEqual([])
  })

  it('saves a routine that lists the same exercise in two rows', async () => {
    api.routines.list.mockResolvedValue([ARM_DAY])
    const { container } = await renderTab()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Edit' })).toBeTruthy())
    fireEvent.click(screen.getByRole('button', { name: 'Edit' }))
    await waitFor(() => expect(rowsOf(container)).toHaveLength(2))

    // Save untouched — the duplicate band rows must survive.
    fireEvent.submit(container.querySelector('form.form'))

    await waitFor(() => expect(api.routines.update).toHaveBeenCalled())
    const [id, payload] = api.routines.update.mock.calls[0]
    expect(id).toBe(9)
    expect(payload.name).toBe('Arm Day')
    expect(payload.exercises).toEqual([
      { id: 51, exercise: 3, weight: 30, reps: 12, sets: 3, notes: '' },
      { id: 52, exercise: 3, weight: 40, reps: 10, sets: 3, notes: '' },
    ])
    expect(screen.queryByText(/listed twice/)).toBeNull()
  })

  it('Cancel drops back to create mode', async () => {
    api.routines.list.mockResolvedValue([SAVED_ROUTINE])
    const { container } = await renderTab()
    await openEdit(container)
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(rowsOf(container)).toHaveLength(0)
    expect(screen.getByPlaceholderText('Routine name').value).toBe('')
    expect(screen.getByRole('button', { name: 'Create Routine' })).toBeTruthy()
  })
})