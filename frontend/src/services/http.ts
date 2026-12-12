import { z } from 'zod'

const csrf = z.object({ headerName: z.literal('X-CSRF-TOKEN'), token: z.string().min(1) })
const problem = z.object({
  detail: z.string().optional(),
  errors: z.array(z.object({ field: z.string(), message: z.string() })).optional(),
})

export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly fields: z.infer<typeof problem>['errors'] = []) {
    super(message)
  }
}

export async function request(path: string, options: RequestInit = {}): Promise<unknown> {
  if (!/^\/(api\/v1\/|actuator\/health$)/.test(path) || path.includes('\\')) {
    throw new Error('Endereço de API inválido.')
  }
  const method = options.method?.toUpperCase() ?? 'GET'
  const headers = new Headers(options.headers)
  const signal = options.signal ?? AbortSignal.timeout(15000)
  if (!['GET', 'HEAD'].includes(method)) {
    // A sessão mantém o cookie. Buscar antes da escrita evita armazenar tokens vencidos.
    const { headerName, token } = csrf.parse(await request('/api/v1/csrf', { signal }))
    headers.set(headerName, token)
  }
  const response = await fetch(path, {
    ...options, method, headers, signal, credentials: 'same-origin', redirect: 'error',
  })
  if (!response.ok) {
    const result = problem.safeParse(await response.json().catch(() => null))
    throw new ApiError(result.data?.detail || 'Não foi possível concluir a solicitação.', response.status, result.data?.errors)
  }
  if (response.status === 204 || method === 'HEAD') return undefined
  return response.json()
}
