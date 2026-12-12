import { afterEach, expect, it, vi } from 'vitest'
import { attach, saveCase, traceInput, traceLimit, transitions, textFields } from './investigations'

const id = '9b510348-b9db-446f-9440-b588719e8993'
const fields = { title: 'Falha', description: 'Erro', expectedBehavior: '', observedBehavior: '' }
const token = { headerName: 'X-CSRF-TOKEN', token: 'teste' }
afterEach(() => vi.unstubAllGlobals())

it('valida os campos obrigatórios e o limite do título', () => {
  expect(textFields.safeParse({ ...fields, title: 'x'.repeat(241) }).success).toBe(false)
  expect(textFields.safeParse({ ...fields, description: ' ' }).success).toBe(false)
  expect(textFields.parse(fields)).toEqual(fields)
})

it('oferece apenas as transições permitidas', () => {
  expect(transitions.CREATED).toEqual(['IN_PROGRESS', 'CANCELLED'])
  expect(transitions.IN_PROGRESS).toEqual(['COMPLETED', 'CANCELLED'])
  expect(transitions.COMPLETED).toEqual([])
  expect(transitions.CANCELLED).toEqual([])
})

it('aplica limite em bytes e rejeita material inválido', () => {
  const limit = 'á'.repeat(traceLimit / 2)
  expect(traceInput.safeParse(limit).success).toBe(true)
  for (const value of [limit + 'x', ' ', '\0', '-----BEGIN PRIVATE KEY-----']) {
    expect(traceInput.safeParse(value).success).toBe(false)
  }
})

it('envia texto bruto com a sessão e preserva a formatação', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(token)).mockResolvedValueOnce(Response.json({
    id, investigationId: id, redacted: true, createdAt: '2026-12-12T00:00:00Z',
  }))
  vi.stubGlobal('fetch', fetch)
  const text = 'Erro\r\n\tat teste\n'
  expect((await attach(id, text)).redacted).toBe(true)
  const [, init] = fetch.mock.calls[1]
  expect(init.body).toBe(text)
  expect(init.headers.get('Content-Type')).toContain('text/plain')
  expect(init.headers.get('X-CSRF-TOKEN')).toBe('teste')
})

it.each(['POST', 'PUT'])('envia a versão somente ao criar (%s)', async method => {
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(token))
    .mockResolvedValueOnce(Response.json({ detail: 'Projeto arquivado' }, { status: 422 }))
  vi.stubGlobal('fetch', fetch)
  await expect(saveCase(fields, id, method === 'PUT' ? id : undefined)).rejects.toMatchObject({ status: 422 })
  const init = fetch.mock.calls[1][1]
  expect(init.method).toBe(method)
  expect(JSON.parse(init.body).projectVersionId).toBe(method === 'POST' ? id : undefined)
})
