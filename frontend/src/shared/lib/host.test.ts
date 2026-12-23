import { expect, it } from 'vitest'
import { isThisMachine } from './host'

it.each(['localhost', 'geosearch.localhost', '127.0.0.1', '[::1]'])('%s is this machine', (host) =>
  expect(isThisMachine(host)).toBe(true),
)

it.each(['192.168.1.5', 'localhost.example.com', 'geosearch.example.com'])('%s is another machine', (host) =>
  expect(isThisMachine(host)).toBe(false),
)
