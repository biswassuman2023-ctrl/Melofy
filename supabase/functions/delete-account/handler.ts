/** What the function needs from Supabase; `index.ts` connects it, the tests stand in for it. */
export interface Accounts {
  /** Asks the Auth server whose token this is. */
  owner(token: string): Promise<{ id: string } | { problem: Problem }>
  /** Deletes the user, and through the database everything that is theirs. */
  remove(id: string): Promise<Removal>
}

export type Problem = 'not-signed-in' | 'gone' | 'unavailable'
export type Removal = 'deleted' | 'gone' | 'failed'

/**
 * Deletes the caller's own account. Whose it is comes only from the token, checked by the Auth
 * server on every call: nothing in the request's body or address is read, so no user can name another.
 *
 * `{"deleted": true}` is only ever said once the user is gone. Asking again is safe.
 */
export async function handle(request: Request, accounts: Accounts): Promise<Response> {
  if (request.method !== 'POST') return answer(405, { error: 'method_not_allowed' })

  const token = /^Bearer ([^\s]+)$/i.exec(request.headers.get('Authorization') ?? '')?.[1]
  if (!token) return answer(401, { error: 'not_signed_in' })

  try {
    const owner = await accounts.owner(token)
    if ('problem' in owner) {
      switch (owner.problem) {
        // Deleted before, but the answer never arrived.
        case 'gone': return answer(200, { deleted: true })
        case 'not-signed-in': return answer(401, { error: 'not_signed_in' })
        case 'unavailable': return answer(503, { error: 'unavailable' })
      }
    }
    const removal = await accounts.remove(owner.id)
    return removal === 'failed' ? answer(500, { error: 'not_deleted' }) : answer(200, { deleted: true })
  } catch {
    // Nothing about the caller is written to the log.
    console.error('delete-account: unexpected failure')
    return answer(500, { error: 'not_deleted' })
  }
}

function answer(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  })
}
