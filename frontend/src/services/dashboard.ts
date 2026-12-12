import { z } from 'zod'
import { request } from './http'

export const statusSchema = z.enum(['CREATED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'])
export const labels = { CREATED: 'Criada', IN_PROGRESS: 'Em andamento', COMPLETED: 'Concluída', CANCELLED: 'Cancelada' }
const count = z.number().int().nonnegative()
const schema = z.object({
  activeProjects: count,
  investigations: z.object({ created: count, inProgress: count, completed: count, cancelled: count }),
  recent: z.array(z.object({
    id: z.string(), title: z.string(), projectName: z.string(), status: statusSchema,
    createdAt: z.iso.datetime({ offset: true }),
  })).max(5),
})

export async function loadDashboard() {
  return schema.parse(await request('/api/v1/dashboard'))
}

export function distribution(counts: z.infer<typeof schema>['investigations']) {
  const groups = [
    { status: 'CREATED', label: 'Criadas', color: '#beacff', value: counts.created },
    { status: 'IN_PROGRESS', label: 'Em andamento', color: '#77b6ff', value: counts.inProgress },
    { status: 'COMPLETED', label: 'Concluídas', color: '#66e6c4', value: counts.completed },
    { status: 'CANCELLED', label: 'Canceladas', color: '#ff9a90', value: counts.cancelled },
  ]
  const total = groups.reduce((sum, group) => sum + group.value, 0)
  let offset = 0
  const segments = !total ? [] : groups.map(({ color, value }) => {
    const start = offset
    offset += value
    return color + ' ' + start / total * 100 + '% ' + offset / total * 100 + '%'
  })
  return { groups, total, background: total ? 'conic-gradient(' + segments.join(',') + ')' : 'var(--line)' }
}
