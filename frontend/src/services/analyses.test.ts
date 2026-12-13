import { afterEach, expect, it, vi } from 'vitest'
import { analysisApi, defaults, type Frame } from './analyses'

const id = '9b510348-b9db-446f-9440-b588719e8993'
const api = analysisApi(id, id)
const token = { headerName: 'X-CSRF-TOKEN', token: 'teste' }
afterEach(() => vi.unstubAllGlobals())

it('envia o token da sessão e só inclui chave em reprocessamentos', async () => {
  const fetch = vi.fn()
  for (const created of [true, false]) {
    fetch.mockResolvedValueOnce(Response.json(token)).mockResolvedValueOnce(Response.json({ id, created }))
  }
  vi.stubGlobal('fetch', fetch)
  expect((await api.submit()).created).toBe(true)
  await api.submit(id)
  const first = fetch.mock.calls[1][1]
  expect(first.method).toBe('POST')
  expect(first.headers.get(token.headerName)).toBe(token.token)
  expect(first.headers.has('Idempotency-Key')).toBe(false)
  expect(fetch.mock.calls[3][1].headers.get('Idempotency-Key')).toBe(id)
})

it('combina filtros sem interpolar texto no caminho', async () => {
  const fetch = vi.fn().mockResolvedValue(Response.json({ items: [], page: 2, size: 10, total: 0 }))
  vi.stubGlobal('fetch', fetch)
  await api.frames(id, { ...defaults, category: 'APPLICATION', relevance: 'HIGH',
    headerLine: 7, q: '  A$1.run & B  ', hideFrameworks: true }, 2)
  const params = new URL(fetch.mock.calls[0][0], 'http://localhost').searchParams
  expect(Object.fromEntries(params)).toEqual({ category: 'APPLICATION', relevance: 'HIGH', headerLine: '7',
    q: 'A$1.run & B', hideFrameworks: 'true', size: '10', page: '2' })
})

it('recusa identificadores inválidos antes de consultar a API', async () => {
  const fetch = vi.fn()
  vi.stubGlobal('fetch', fetch)
  await expect(analysisApi(id, '../x').history(0)).rejects.toThrow()
  await expect(api.detail('../x')).rejects.toThrow()
  expect(fetch).not.toHaveBeenCalled()
})

it('rejeita detalhes com estado desconhecido', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({
    summary: { id, stackTraceId: id, projectVersionId: id, revision: 'v1', parserVersion: '1',
      createdAt: '2026-01-10T13:30:00Z', status: 'INVALID', exceptionCount: 0, frameCount: 0, warningCount: 0 },
    exceptions: [], warnings: [], deepestCauseLine: null,
  })))
  await expect(api.detail(id)).rejects.toThrow()
})

it.each([{ frameId: 2 }, { revision: 'other' }, { relativePath: 'Other.java' }, { lineNumber: 2 }])(
  'impede exibição de referência divergente %o', async patch => {
    const file = { frameId: 1, revision: 'hash', relativePath: 'App.java', lineNumber: 1, content: 'class App {}' }
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ ...file, ...patch })))
    const frame = { id: 1, lineNumber: 1, relativePath: 'App.java' } as Frame
    await expect(api.source(id, frame, 'hash', new AbortController().signal)).rejects.toThrow('Referência divergente')
  })
