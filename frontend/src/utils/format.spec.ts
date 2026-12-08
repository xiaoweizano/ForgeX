import { describe, expect, it } from 'vitest'
import { formatBytes, formatDateTime, formatNumber, formatUptime, percentOf } from '@/utils/format'

describe('format utilities', () => {
  it('formats byte counts across units', () => {
    expect(formatBytes(0)).toBe('0 B')
    expect(formatBytes(512)).toBe('512 B')
    expect(formatBytes(1024)).toBe('1.0 KB')
    expect(formatBytes(10 * 1024 * 1024)).toBe('10.0 MB')
    expect(formatBytes(undefined)).toBe('—')
    expect(formatBytes(-1)).toBe('—')
  })

  it('formats uptime for seconds, minutes, hours and days', () => {
    expect(formatUptime(42)).toBe('42s')
    expect(formatUptime(90)).toBe('1m')
    expect(formatUptime(3661)).toBe('1h 1m')
    expect(formatUptime(2 * 86_400 + 3 * 3_600)).toBe('2d 3h')
    expect(formatUptime(null)).toBe('—')
  })

  it('formats numbers and invalid dates safely', () => {
    expect(formatNumber(5000)).toBe('5,000')
    expect(formatNumber(undefined)).toBe('—')
    expect(formatDateTime('not-a-date')).toBe('—')
    expect(formatDateTime('2026-12-05T07:00:00Z')).not.toBe('—')
  })

  it('clamps percentages', () => {
    expect(percentOf(50, 100)).toBe(50)
    expect(percentOf(200, 100)).toBe(100)
    expect(percentOf(-5, 100)).toBe(0)
    expect(percentOf(5, 0)).toBe(0)
  })
})
