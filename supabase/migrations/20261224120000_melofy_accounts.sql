-- Melofy accounts (roadmap Stage 4): who has one, and nothing else.
-- The name, address and picture stay in auth.users. No library data is kept anywhere (that is Stage 5).

create table public.accounts (
    -- The Melofy account is the Supabase user: made once, and never changed.
    id uuid primary key references auth.users (id) on delete cascade,
    created_at timestamptz not null default now()
);

comment on table public.accounts is 'One row for each Melofy account. Made by a trigger, removed with the user.';

alter table public.accounts enable row level security;

-- Nobody but the server writes here, and a user may only read their own row. The grants and the
-- policy are two separate locks: either one alone would keep others out.
revoke all on table public.accounts from public, anon, authenticated;
grant select on table public.accounts to authenticated;
grant select on table public.accounts to service_role;

create policy "A user reads their own account"
    on public.accounts for select
    to authenticated
    using ((select auth.uid()) = id);

-- Runs as its owner, because the new user has no right to write the row.
create function public.make_account() returns trigger
    language plpgsql
    security definer
    set search_path = ''
as $$
begin
    insert into public.accounts (id) values (new.id) on conflict (id) do nothing;
    return new;
end;
$$;

revoke all on function public.make_account() from public, anon, authenticated;

create trigger make_account_for_new_user
    after insert on auth.users
    for each row execute function public.make_account();

-- Anyone who signed in before this ran.
insert into public.accounts (id) select id from auth.users on conflict (id) do nothing;
