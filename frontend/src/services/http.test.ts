import { afterEach, expect, it, vi } from 'vitest'
import { ApiError, request } from './http'

afterEach(() => { vi.unstubAllGlobals() })

it('consulta sem pedir CSRF', async () => {
  const fetch = vi.fn().mockResolvedValue(Response.json({ total: 0 }))
  vi.stubGlobal('fetch', fetch)
  expect(await request('/api/v1/projects')).toEqual({ total: 0 })
  expect(fetch).toHaveBeenCalledTimes(1)
})

it('envia o token da sessão e aceita resposta sem corpo', async () => {
  const fetch = vi.fn()
    .mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', token: 'teste' }))
    .mockResolvedValueOnce(new Response(null, { status: 204 }))
  vi.stubGlobal('fetch', fetch)
  expect(await request('/api/v1/projects/1', { method: 'DELETE' })).toBeUndefined()
  expect(fetch.mock.calls[0][0]).toBe('/api/v1/csrf')
  expect(fetch.mock.calls[1][1].headers.get('X-CSRF-TOKEN')).toBe('teste')
  expect(fetch.mock.calls[1][1].credentials).toBe('same-origin')
})

it('interrompe a escrita quando a sessão falha', async () => {
  const fetch = vi.fn().mockResolvedValue(new Response(null, { status: 403 }))
  vi.stubGlobal('fetch', fetch)
  await expect(request('/api/v1/projects', { method: 'POST' })).rejects.toBeInstanceOf(ApiError)
  expect(fetch).toHaveBeenCalledTimes(1)
})

it('preserva erros por campo do ProblemDetail', async () => {
  const errors = [{ field: 'name', message: 'Campo obrigatório.' }]
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ detail: 'Dados inválidos', errors }, { status: 400 })))
  await expect(request('/api/v1/projects')).rejects.toMatchObject({ message: 'Dados inválidos', fields: errors, status: 400 })
})

it('recusa endereços externos', async () => {
  await expect(request('//example.com')).rejects.toThrow('Endereço de API inválido.')
})
