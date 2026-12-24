-- Two made-up users try to reach each other's account. Run it in the project's SQL editor: it says
-- "Accounts are isolated", or stops at the first rule that is broken. Everything is rolled back.
begin;

insert into auth.users (id, email) values
    ('00000000-0000-4000-8000-00000000000a', 'a@melofy.test'),
    ('00000000-0000-4000-8000-00000000000b', 'b@melofy.test');

do $$
begin
    assert (select count(*) from public.accounts where id::text like '00000000-0000-4000-8000-%') = 2, 'a new user gets an account';
    assert (select relrowsecurity from pg_class where oid = 'public.accounts'::regclass), 'row level security is on';
end $$;

-- As user A, the way a request with A's token runs.
set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-00000000000a","role":"authenticated"}', true);

do $$
begin
    assert (select array_agg(id::text) from public.accounts) = array['00000000-0000-4000-8000-00000000000a'], 'A sees only A';
    assert not exists (select from public.accounts where id = '00000000-0000-4000-8000-00000000000b'), 'A cannot read B';

    begin
        update public.accounts set created_at = now();
        raise exception 'BROKEN: an account can be changed';
    exception when insufficient_privilege then null;
    end;
    begin
        delete from public.accounts;
        raise exception 'BROKEN: an account row can be deleted';
    exception when insufficient_privilege then null;
    end;
    begin
        insert into public.accounts (id) values ('00000000-0000-4000-8000-00000000000c');
        raise exception 'BROKEN: an account can be made up';
    exception when insufficient_privilege then null;
    end;
    begin
        perform public.make_account();
        raise exception 'BROKEN: the trigger function can be called';
    exception when insufficient_privilege then null;
    end;
end $$;

-- A signed-in request with no user in it.
select set_config('request.jwt.claims', '{"role":"authenticated"}', true);
do $$ begin assert (select count(*) from public.accounts) = 0, 'no user, no rows'; end $$;

-- With only the key that is in the app.
reset role;
set local role anon;
do $$
begin
    perform 1 from public.accounts;
    raise exception 'BROKEN: accounts can be read without signing in';
exception when insufficient_privilege then null;
end $$;

-- Deleting the user takes the account with it, and nobody else's.
reset role;
delete from auth.users where id = '00000000-0000-4000-8000-00000000000a';
do $$
begin
    assert not exists (select from public.accounts where id = '00000000-0000-4000-8000-00000000000a'), 'A is gone';
    assert exists (select from public.accounts where id = '00000000-0000-4000-8000-00000000000b'), 'B is still there';
end $$;

rollback;
select 'Accounts are isolated' as result;
