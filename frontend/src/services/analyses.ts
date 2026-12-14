import { z } from 'zod'
import { request } from './http'

const count = z.int().nonnegative()
const index = z.int().positive()
const text = z.string().nullable()
const pagination = z.object({ total: count, page: count, size: index })
const summary = z.object({
  id: z.uuid(), stackTraceId: z.uuid(), projectVersionId: z.uuid(), revision: z.string(),
  parserVersion: z.string(), createdAt: z.iso.datetime({ offset: true }),
  status: z.enum(['COMPLETE', 'PARTIAL', 'UNRECOGNIZED']),
  exceptionCount: count, frameCount: count, warningCount: count,
})
const exception = z.object({
  headerLine: index, parentLine: index.nullable(), depth: count, relation: z.enum(['ROOT', 'CAUSE', 'SUPPRESSED']),
  qualifiedName: z.string(), simpleName: z.string(), message: text, frameCount: count,
})
const detail = z.object({
  summary, deepestCauseLine: index.nullable(), exceptions: z.array(exception),
  warnings: z.array(z.object({ code: z.string(), traceLine: index, hiddenCount: index.nullish() })),
})
const frame = z.object({
  id: index, headerLine: index, position: index, traceLine: index, markerLine: index.nullable(),
  origin: z.enum(['EXPLICIT', 'RECONSTRUCTED']), moduleName: text, className: z.string(),
  simpleClassName: z.string(), methodName: z.string(), location: z.enum(['SOURCE', 'NATIVE', 'UNKNOWN']),
  fileName: text, lineNumber: index.nullable(), category: z.enum(['APPLICATION', 'JDK', 'LIBRARY', 'FRAMEWORK', 'GENERATED', 'UNKNOWN']),
  rule: z.string(), matchedPrefix: text, relevance: z.enum(['HIGH', 'MEDIUM', 'LOW', 'CONTEXTUAL']),
  reasons: z.array(z.string()), sourceStatus: z.string(), relativePath: text,
})
const source = z.object({ frameId: index, revision: z.string(), relativePath: z.string(), lineNumber: index, content: z.string() })
export type Analysis = z.infer<typeof detail>
export type Frame = z.infer<typeof frame>
export type Source = z.infer<typeof source>
export type Filters = { q: string, category: string, relevance: string, headerLine?: number, hideFrameworks: boolean }
export const defaults: Filters = { q: '', category: '', relevance: '', hideFrameworks: false }
export const analysisPath = (id: string, trace: string, analysisId: string) =>
  '/investigacoes/' + id + '/anexos/' + trace + '/analises/' + analysisId

const base = (id: string, trace: string) =>
  '/api/v1/investigations/' + z.uuid().parse(id) + '/stack-traces/' + z.uuid().parse(trace) + '/analyses'
export function analysisApi(id: string, trace: string) {
  const path = (analysis: string) => base(id, trace) + '/' + z.uuid().parse(analysis)
  return {
    async submit(key?: string) {
      const headers = key ? { 'Idempotency-Key': z.uuid().parse(key) } : undefined
      return z.object({ id: z.uuid(), created: z.boolean() }).parse(await request(base(id, trace), {
        method: 'POST', headers, signal: AbortSignal.timeout(60000),
      }))
    },
    async history(page: number) {
      return pagination.extend({ items: z.array(summary) }).parse(await request(base(id, trace) + '?size=10&page=' + page))
    },
    async detail(analysis: string) {
      return detail.parse(await request(path(analysis)))
    },
    async frames(analysis: string, filters: Filters, page: number, signal?: AbortSignal) {
      const params = new URLSearchParams({ size: '10', page: String(page) })
      if (filters.category) params.set('category', filters.category)
      if (filters.relevance) params.set('relevance', filters.relevance)
      if (filters.headerLine) params.set('headerLine', String(filters.headerLine))
      if (filters.hideFrameworks) params.set('hideFrameworks', 'true')
      if (filters.q.trim()) params.set('q', filters.q.trim())
      return pagination.extend({ items: z.array(frame) }).parse(await request(path(analysis) + '/frames?' + params,
        { signal: signal ? AbortSignal.any([signal, AbortSignal.timeout(30000)]) : undefined }))
    },
    async source(analysis: string, frame: Frame, revision: string, signal: AbortSignal) {
      const result = source.parse(await request(path(analysis) + '/frames/' + index.parse(frame.id) + '/source',
        { signal: AbortSignal.any([signal, AbortSignal.timeout(30000)]), cache: 'no-store' }))
      if (result.frameId !== frame.id || result.revision !== revision || result.lineNumber !== frame.lineNumber
          || result.relativePath !== frame.relativePath) throw new Error('Referência divergente.')
      return result
    },
  }
}
