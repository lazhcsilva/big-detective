import { z } from 'zod'
import { request } from './http'

export const projectInput = z.object({
  name: z.string().trim().min(1, 'Informe o nome.').max(160, 'Use até 160 caracteres.'),
  sourcePath: z.string().min(1, 'Informe o diretório.').regex(/^(\/|[A-Za-z]:[\\/])/, 'Informe um caminho absoluto.'),
  description: z.string(),
})
export const versionInput = z.object({
  revision: z.string().trim().min(1, 'Informe a revisão.').max(512, 'Use até 512 caracteres.'),
  branch: z.string().trim().max(4096, 'Use até 4096 caracteres.'),
})
const base = z.object({ id: z.uuid(), createdAt: z.iso.datetime({ offset: true }) })
const project = base.extend({
  name: z.string(), description: z.string().nullable(), sourcePath: z.string().nullable(),
  updatedAt: z.iso.datetime({ offset: true }),
})
const version = base.extend({ revision: z.string(), branch: z.string().nullable(), projectId: z.uuid() })
export type Project = z.infer<typeof project>
export const pageSize = 10
const pagination = z.object({ total: z.number().int().nonnegative() })
const projects = pagination.extend({ items: z.array(project) })
const versions = pagination.extend({ items: z.array(version) })
const root = '/api/v1/projects'

function json(value: unknown) {
  return { body: JSON.stringify(value), headers: { 'Content-Type': 'application/json' } }
}

export async function listProjects(name: string, page: number) {
  const params = new URLSearchParams({ name, page: String(page), size: String(pageSize) })
  return projects.parse(await request(root + '?' + params))
}

export async function getProject(id: string) {
  return project.parse(await request(root + '/' + z.uuid().parse(id)))
}

export async function saveProject(input: z.infer<typeof projectInput>, id?: string) {
  const data = await request(id ? root + '/' + id : root, {
    method: id ? 'PUT' : 'POST', ...json(projectInput.parse(input)),
  })
  return project.parse(data)
}

export function archiveProject(id: string) {
  return request(root + '/' + id, { method: 'DELETE' })
}

export async function listVersions(id: string, page: number) {
  return versions.parse(await request(root + '/' + id + '/versions?page=' + page + '&size=' + pageSize))
}

export async function addVersion(id: string, input?: z.infer<typeof versionInput>) {
  const url = root + '/' + id + '/versions'
  const data = input
    ? await request(url, { method: 'POST', ...json(versionInput.parse(input)) })
    : await request(url + '/git', { method: 'POST' })
  return version.parse(data)
}
