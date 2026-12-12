import { z } from 'zod'
import { request } from './http'

export const health = z.object({ status: z.literal('UP') })

export async function checkHealth() {
  return health.parse(await request('/actuator/health'))
}
