import { expect, it } from 'vitest'
import { health } from './health'

it('só aceita UP como serviço operacional', () => {
  expect(health.safeParse({ status: 'UP' }).success).toBe(true)
  expect(health.safeParse({ status: 'DOWN' }).success).toBe(false)
  expect(health.safeParse({}).success).toBe(false)
})
