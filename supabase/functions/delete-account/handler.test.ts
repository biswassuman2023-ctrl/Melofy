// node --test supabase/functions/delete-account/handler.test.ts
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { type Accounts, handle, type Removal } from './handler.ts'

/** Two users with a token each. */
function backend(removal: Removal = 'deleted') {
  const users = new Set(['user-a', 'user-b'])
  const accounts: Accounts = {
    owner: async (token) => {
      const id = { 'token-a': 'user-a', 'token-b': 'user-b' }[token]
      if (token === 'token-down') return { problem: 'unavailable' }
      if (!id) return { problem: 'not-signed-in' }
      return users.has(id) ? { id } : { problem: 'gone' }
    },
    remove: async (id) => {
      if (removal === 'deleted') users.delete(id)
      return removal
    },
  }
  return { users, accounts }
}

const call = (authorization?: string, body?: string, method = 'POST') =>
  new Request('https://melofy.test/functions/v1/delete-account?id=user-b', {
    method,
    headers: authorization ? { Authorization: authorization } : {},
    body: method === 'POST' ? body : undefined,
  })

test('the caller\'s own account is deleted, whoever the request names', async () => {
  const { users, accounts } = backend()
  const response = await handle(call('Bearer token-a', '{"id":"user-b","user_id":"user-b"}'), accounts)
  assert.equal(response.status, 200)
  assert.deepEqual(await response.json(), { deleted: true })
  assert.deepEqual([...users], ['user-b'])
})

test('without a token that the server accepts nothing happens', async () => {
  const { users, accounts } = backend()
  for (const authorization of [undefined, '', 'token-a', 'Basic token-a', 'Bearer ', 'Bearer made-up', 'Bearer token-a token-b']) {
    assert.equal((await handle(call(authorization), accounts)).status, 401, String(authorization))
  }
  assert.equal((await handle(call('Bearer token-a', undefined, 'GET'), accounts)).status, 405)
  assert.equal(users.size, 2)
})

test('a deletion that failed is never called done', async () => {
  const { users, accounts } = backend('failed')
  const response = await handle(call('Bearer token-a'), accounts)
  assert.equal(response.status, 500)
  assert.deepEqual(await response.json(), { error: 'not_deleted' })
  assert.equal(users.size, 2)

  assert.equal((await handle(call('Bearer token-down'), accounts)).status, 503)
  const broken: Accounts = { ...accounts, remove: () => Promise.reject(new Error('secret detail')) }
  const crashed = await handle(call('Bearer token-a'), broken)
  assert.equal(crashed.status, 500)
  assert.ok(!(await crashed.text()).includes('secret'))
})

test('asking again after the answer was lost is still true', async () => {
  const { accounts } = backend()
  await handle(call('Bearer token-a'), accounts)
  const again = await handle(call('Bearer token-a'), accounts)
  assert.deepEqual([again.status, await again.json()], [200, { deleted: true }])
})
