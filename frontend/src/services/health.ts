import { z } from 'zod'

export const health = z.object({ status: z.literal('UP') })

export async function checkHealth() {
  const response = await fetch('/actuator/health')
  if (!response.ok) throw new Error('API indisponível')
  return health.parse(await response.json())
}
