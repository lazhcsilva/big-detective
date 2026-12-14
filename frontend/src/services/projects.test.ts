import { afterEach, expect, it, vi } from 'vitest'
import { addVersion, listProjects, projectInput, saveProject, versionInput } from './projects'

const id = '9b510348-b9db-446f-9440-b588719e8993'
const createdAt = '2026-12-12T19:30:00Z'
const input = { name: 'ERP', sourcePath: '/repos/erp', description: '' }
const token = { headerName: 'X-CSRF-TOKEN', token: 'teste' }
afterEach(() => { vi.unstubAllGlobals() })

it('valida o nome e o caminho absoluto antes do envio', () => {
  expect(projectInput.safeParse({ ...input, name: '  ' }).success).toBe(false)
  expect(projectInput.safeParse({ ...input, name: 'A'.repeat(161) }).success).toBe(false)
  expect(projectInput.safeParse({ ...input, sourcePath: 'repos/erp' }).success).toBe(false)
  expect(projectInput.parse({ ...input, name: ' ERP ' })).toEqual(input)
})

it('preserva o termo de busca com caracteres especiais e a página', async () => {
  const fetch = vi.fn().mockResolvedValue(Response.json({ items: [], total: 0 }))
  vi.stubGlobal('fetch', fetch)
  await listProjects('A & B', 2)
  expect(fetch.mock.calls[0][0]).toBe('/api/v1/projects?name=A+%26+B&page=2&size=10')
})

it.each(['POST', 'PUT'])('salva um projeto com %s e CSRF', async method => {
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(token))
    .mockResolvedValueOnce(Response.json({ ...input, id, createdAt, updatedAt: createdAt }))
  vi.stubGlobal('fetch', fetch)
  await saveProject(input, method === 'PUT' ? id : undefined)
  const [url, init] = fetch.mock.calls[1]
  expect(url).toBe('/api/v1/projects' + (method === 'PUT' ? '/' + id : ''))
  expect(init.method).toBe(method)
  expect(init.headers.get('X-CSRF-TOKEN')).toBe('teste')
  expect(JSON.parse(init.body)).toEqual(input)
})

it('rejeita revisão vazia e envia HEAD sem corpo', async () => {
  expect(versionInput.safeParse({ revision: ' ', branch: '' }).success).toBe(false)
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(token))
    .mockResolvedValueOnce(Response.json({ id, projectId: id, revision: 'abc', branch: null, createdAt }))
  vi.stubGlobal('fetch', fetch)
  await addVersion(id)
  expect(fetch.mock.calls[1][0]).toBe('/api/v1/projects/' + id + '/versions/git')
  expect(fetch.mock.calls[1][1].body).toBeUndefined()
})

it('mantém o detalhe de conflito de revisão', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(Response.json(token))
    .mockResolvedValueOnce(Response.json({ detail: 'Revisão duplicada.' }, { status: 409 }))
  vi.stubGlobal('fetch', fetch)
  await expect(addVersion(id, { revision: 'v1', branch: '' })).rejects.toMatchObject({
    status: 409, message: 'Revisão duplicada.',
  })
})

it('normaliza pacotes e preserva lista vazia explícita e herança', async () => {
  const fetch = vi.fn().mockImplementation(async (url: string) => Response.json(
    url.endsWith('/csrf') ? token : { ...input, id, createdAt, updatedAt: createdAt }))
  vi.stubGlobal('fetch', fetch)
  for (const [packageText, inheritPackages, expected] of [
    [' com.loja \r\ncom.api\ncom.loja', false, ['com.loja', 'com.api']],
    ['', false, []], ['com.api', true, undefined],
  ] as const) {
    await saveProject({ ...input, packageText, inheritPackages }, id)
    const body = JSON.parse(fetch.mock.calls.at(-1)![1].body)
    expect(body.applicationPackages).toEqual(expected)
    expect(body.inheritPackages).toBe(inheritPackages)
    expect(body.packageText).toBeUndefined()
  }
})

it.each(['com.*', 'com..loja', '9app', 'a'.repeat(256), Array.from({ length: 51 }, (_, i) => 'pkg' + i).join('\n')])(
  'rejeita prefixos inválidos e excesso de pacotes', packageText => {
    expect(projectInput.safeParse({ ...input, packageText }).success).toBe(false)
  })
