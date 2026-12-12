import { afterEach, expect, it, vi } from 'vitest'
import { distribution, loadDashboard } from './dashboard'

afterEach(() => { vi.unstubAllGlobals() })

it('mantém o gráfico neutro sem investigações', () => {
  const chart = distribution({ created: 0, inProgress: 0, completed: 0, cancelled: 0 })
  expect(chart.total).toBe(0)
  expect(chart.background).toBe('var(--line)')
})

it('contabiliza todos os estados e calcula os limites das fatias', () => {
  const chart = distribution({ created: 1, inProgress: 2, completed: 4, cancelled: 1 })
  expect(chart.total).toBe(8)
  expect(chart.background).toContain('12.5% 37.5%')
  expect(chart.background).toContain('87.5% 100%')
})

it('rejeita resposta incompleta em vez de exibir totais falsos', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ activeProjects: 0 })))
  await expect(loadDashboard()).rejects.toThrow()
})
