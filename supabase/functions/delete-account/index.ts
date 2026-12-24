import { createClient, isAuthApiError } from 'npm:@supabase/supabase-js@2.121.0'
import { type Accounts, handle } from './handler.ts'

// Supabase gives these to its functions. The secret key never leaves this server.
const url = Deno.env.get('SUPABASE_URL')!
const secretKey = JSON.parse(Deno.env.get('SUPABASE_SECRET_KEYS') ?? '{}').default ?? Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!

const admin = createClient(url, secretKey, {
  auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
})

const accounts: Accounts = {
  // Not only the token's signature: the Auth server also says whether its session was signed out.
  async owner(token) {
    const { data, error } = await admin.auth.getUser(token)
    if (data?.user) return { id: data.user.id }
    if (isAuthApiError(error)) {
      if (error.code === 'user_not_found') return { problem: 'gone' }
      if (error.status === 401 || error.status === 403) return { problem: 'not-signed-in' }
    }
    if (error?.name === 'AuthSessionMissingError') return { problem: 'not-signed-in' }
    return { problem: 'unavailable' }
  },

  // A real deletion, not a soft one. public.accounts goes with the user (on delete cascade).
  async remove(id) {
    const { error } = await admin.auth.admin.deleteUser(id)
    if (!error) return 'deleted'
    if (isAuthApiError(error) && error.code === 'user_not_found') return 'gone'
    console.error('delete-account: the Auth server refused', error.status, error.code)
    return 'failed'
  },
}

Deno.serve((request) => handle(request, accounts))
