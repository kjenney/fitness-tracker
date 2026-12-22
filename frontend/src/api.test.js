import { describe, it, expect } from 'vitest'
import { todayStr } from './api.js'

describe('todayStr', () => {
  it('uses the device-local day, not UTC (web and Android must target the same day)', () => {
    // 2026-12-22 20:00 in New York == 2026-12-23T01:00Z. The UTC date has
    // already rolled over to Dec 23, but the local day is still Dec 22 —
    // the old toISOString() implementation returned the UTC one.
    const prev = process.env.TZ
    process.env.TZ = 'America/New_York'
    try {
      expect(todayStr(new Date('2026-12-23T01:00:00Z'))).toBe('2026-12-22')
      expect(todayStr(new Date('2026-12-22T12:00:00Z'))).toBe('2026-12-22')
    } finally {
      process.env.TZ = prev
    }
  })

  it('defaults to the current local day, zero-padded', () => {
    const now = new Date()
    const pad = (n) => String(n).padStart(2, '0')
    expect(todayStr()).toBe(`${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`)
  })
})