const BASE = '/api'

async function req(path, options = {}) {
  const res = await fetch(BASE + path, {
    headers: { 'Content-Type': 'application/json' },
    ...options,
  })
  if (!res.ok) {
    let detail = res.statusText
    try {
      const body = await res.json()
      detail = JSON.stringify(body)
    } catch { /* ignore */ }
    throw new Error(`HTTP ${res.status}: ${detail}`)
  }
  if (res.status === 204) return null
  return res.json()
}

export const api = {
  summary: () => req('/summary/'),
  exercises: () => req('/exercises/'),
  workouts: {
    list: (date) => req('/workouts/' + (date ? `?date=${date}` : '')),
    create: (data) => req('/workouts/', { method: 'POST', body: JSON.stringify(data) }),
    update: (id, data) => req(`/workouts/${id}/`, { method: 'PATCH', body: JSON.stringify(data) }),
    remove: (id) => req(`/workouts/${id}/`, { method: 'DELETE' }),
  },
  food: {
    list: (date) => req('/food/' + (date ? `?date=${date}` : '')),
    create: (data) => req('/food/', { method: 'POST', body: JSON.stringify(data) }),
    remove: (id) => req(`/food/${id}/`, { method: 'DELETE' }),
  },
  bodycomp: {
    list: () => req('/bodycomp/'),
    create: (data) => req('/bodycomp/', { method: 'POST', body: JSON.stringify(data) }),
    remove: (id) => req(`/bodycomp/${id}/`, { method: 'DELETE' }),
  },
  routines: {
    list: () => req('/routines/'),
    create: (data) => req('/routines/', { method: 'POST', body: JSON.stringify(data) }),
    update: (id, data) => req(`/routines/${id}/`, { method: 'PATCH', body: JSON.stringify(data) }),
    remove: (id) => req(`/routines/${id}/`, { method: 'DELETE' }),
    // Seed a day's workout log with the routine's exercises (defaults to today).
    populate: (id, day) => req(`/routines/${id}/populate/`, { method: 'POST', body: JSON.stringify({ date: day }) }),
  },
  workoutsToRoutine: (data) => req('/workouts/to-routine/', { method: 'POST', body: JSON.stringify(data) }),
  importExport: {
    // Export returns raw JSON (a fixture), so fetch directly and hand back a Blob.
    export: async () => {
      const res = await fetch(BASE + '/import-export/export/', { headers: { 'Accept': 'application/json' } })
      if (!res.ok) throw new Error(`Export failed: HTTP ${res.status}`)
      const m = (res.headers.get('Content-Disposition') || '').match(/filename="?([^"]+)"?/i)
      const filename = (m && m[1]) || 'fitness-export.json'
      return { blob: await res.blob(), filename }
    },
    import: (fixture) => req('/import-export/import/', { method: 'POST', body: JSON.stringify(fixture) }),
  },
}

// The device's LOCAL calendar day, zero-padded YYYY-MM-DD. Deliberately not
// `toISOString()` (UTC): the Android app logs with the device-local date, and
// after ~7pm Eastern a UTC-based "today" would roll over to tomorrow — the
// web and Android tabs would then target different days for the same workout.
export const todayStr = (d = new Date()) =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
export const fmtDate = (iso) => new Date(iso + 'T00:00:00').toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' })
