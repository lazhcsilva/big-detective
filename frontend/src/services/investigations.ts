import { z } from 'zod'
import { statusSchema } from './dashboard'
import { request } from './http'

const root = '/api/v1/investigations'
const date = z.iso.datetime({ offset: true })
const base = z.object({ id: z.uuid(), createdAt: date })
const item = base.extend({
  title: z.string(), description: z.string(), expectedBehavior: z.string().nullable(),
  observedBehavior: z.string().nullable(), projectVersionId: z.uuid(), status: statusSchema, updatedAt: date,
})
const context = z.object({
  projectId: z.uuid(), projectName: z.string(), revision: z.string(), branch: z.string().nullable(), archived: z.boolean(),
})
const trace = base.extend({ investigationId: z.uuid(), redacted: z.boolean() })
const pagination = z.object({ total: z.number().int().nonnegative() })
export type Investigation = z.infer<typeof item>
export type Status = Investigation['status']
export const transitions: Record<Status, Status[]> = {
  CREATED: ['IN_PROGRESS', 'CANCELLED'], IN_PROGRESS: ['COMPLETED', 'CANCELLED'], COMPLETED: [], CANCELLED: [],
}

export const textFields = z.object({
  title: z.string().trim().min(1, 'Informe o título.').max(240),
  description: z.string().trim().min(1, 'Descreva o problema.'),
  expectedBehavior: z.string(), observedBehavior: z.string(),
})
export const traceLimit = 256 * 1024
export const traceBytes = (text: string) => new TextEncoder().encode(text).length
export const traceInput = z.string().refine(value => !!value.trim() && !value.includes('\0'), 'Informe um texto válido.')
  .refine(value => traceBytes(value) <= traceLimit, 'Limite de 256 KiB excedido.')
  .refine(value => !/-----BEGIN [^-\r\n]*PRIVATE KEY-----/i.test(value), 'Remova a chave privada antes do envio.')

const json = (method: string, body: unknown) => ({
  method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
})
export async function searchCases(params: URLSearchParams) {
  return pagination.extend({ items: z.array(item) }).parse(await request(root + '?' + params))
}
export async function loadCase(id: string) {
  const path = root + '/' + z.uuid().parse(id)
  const [record, project] = await Promise.all([request(path), request(path + '/context')])
  return { record: item.parse(record), project: context.parse(project) }
}
export async function saveCase(fields: z.infer<typeof textFields>, version: string, id?: string) {
  const data = textFields.parse(fields)
  const result = id ? await request(root + '/' + id, json('PUT', data))
    : await request(root, json('POST', { ...data, projectVersionId: z.uuid().parse(version) }))
  return item.parse(result)
}
export async function changeCase(id: string, action: Status | 'archive') {
  const url = root + '/' + id
  if (action === 'archive') return request(url, { method: 'DELETE' })
  return item.parse(await request(url + '/status', json('PATCH', { status: action })))
}
const attachments = (id: string) => root + '/' + id + '/stack-traces'
export async function traces(id: string, page: number) {
  return pagination.extend({ items: z.array(trace) }).parse(await request(attachments(id) + '?size=10&page=' + page))
}
export async function attach(id: string, content: string) {
  return trace.parse(await request(attachments(id), {
    method: 'POST', headers: { 'Content-Type': 'text/plain;charset=UTF-8' }, body: traceInput.parse(content),
  }))
}
export async function readTrace(id: string, traceId: string) {
  return trace.extend({ content: z.string() }).parse(await request(attachments(id) + '/' + traceId))
}
