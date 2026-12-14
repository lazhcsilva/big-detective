import { z } from 'zod'
import { request } from './http'

const identifier = /^[\p{L}\p{Nl}\p{Sc}\p{Pc}][\p{L}\p{Nl}\p{Sc}\p{Pc}\p{Mn}\p{Mc}\p{Nd}]*$/u
function packageList(text: string) {
  return [...new Set(text.split(/\r?\n/).map(value => value.trim()).filter(Boolean))]
}

export const projectInput = z.object({
  name: z.string().trim().min(1, 'Informe o nome.').max(160, 'Use até 160 caracteres.'),
  sourcePath: z.string().min(1, 'Informe o diretório.').regex(/^(\/|[A-Za-z]:[\\/])/, 'Informe um caminho absoluto.'),
  description: z.string(),
  packageText: z.string().superRefine((text, ctx) => {
    const values = packageList(text)
    if (values.length > 50) ctx.addIssue({ code: 'custom', message: 'Informe até 50 pacotes.' })
    if (values.some(value => value.length > 255 || !value.split('.').every(part => identifier.test(part)))) {
      ctx.addIssue({ code: 'custom', message: 'Use um pacote Java por linha, com até 255 caracteres e sem curingas.' })
    }
  }).optional(),
  inheritPackages: z.boolean().optional(),
})
export const versionInput = z.object({
  revision: z.string().trim().min(1, 'Informe a revisão.').max(512, 'Use até 512 caracteres.'),
  branch: z.string().trim().max(4096, 'Use até 4096 caracteres.'),
})
const base = z.object({ id: z.uuid(), createdAt: z.iso.datetime({ offset: true }) })
const project = base.extend({
  name: z.string(), description: z.string().nullable(), sourcePath: z.string().nullable(),
  applicationPackages: z.array(z.string()).default([]), inheritPackages: z.boolean().default(true),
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
  const { packageText, inheritPackages, ...fields } = projectInput.parse(input)
  const applicationPackages = packageText === undefined || inheritPackages ? undefined : packageList(packageText)
  const data = await request(id ? root + '/' + id : root, {
    method: id ? 'PUT' : 'POST', ...json({ ...fields, applicationPackages, inheritPackages }),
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
