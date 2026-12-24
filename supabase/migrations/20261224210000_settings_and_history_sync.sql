-- Stage 6: two things a user may also keep the same on all their phones, each only if they turn it
-- on there: some settings, and what they played (CLAUDE.md §7.26). Nothing of Stage 5 changes.

-- One row per setting. The phone decides which settings those are; none is a secret.
create table public.user_settings (
  user_id uuid not null references public.accounts (id) on delete cascade,
  name text not null check (name ~ '^[a-z0-9_-]{1,60}$'),
  value text not null check (char_length(value) between 1 and 100),
  stamp bigint not null,
  device uuid not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, name)
);

create table public.history_heads (
  user_id uuid primary key references public.accounts (id) on delete cascade,
  rev bigint not null default 0
);

-- How often each phone played a song. A phone only ever says its own number, so sending it twice
-- changes nothing; the plays of a song are the sum. The song's words stand here and not with the
-- library's songs, so that clearing the history leaves nothing of it.
create table public.history_plays (
  user_id uuid not null references public.accounts (id) on delete cascade,
  song_key text not null check (char_length(song_key) between 3 and 400),
  device uuid not null,
  song jsonb not null check (jsonb_typeof(song) = 'object' and char_length(song ->> 'title') between 1 and 500 and pg_column_size(song) < 12000),
  plays integer not null check (plays between 1 and 1000000),
  last_at bigint not null,
  rev bigint not null,
  primary key (user_id, song_key, device)
);
create index history_plays_rev on public.history_plays (user_id, rev);

-- What the user took out of their history, up to when. An empty key: all of it.
create table public.history_forgotten (
  user_id uuid not null references public.accounts (id) on delete cascade,
  song_key text not null check (char_length(song_key) <= 400),
  at bigint not null,
  rev bigint not null,
  primary key (user_id, song_key)
);

-- The same two locks as in Stage 5. What was played may be deleted: that is what clearing means.
do $$
declare t text;
begin
  foreach t in array array['user_settings', 'history_heads', 'history_plays', 'history_forgotten'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on table public.%I from public, anon, authenticated', t);
    execute format('grant select, insert, update on table public.%I to authenticated', t);
    execute format('create policy "Own rows only" on public.%I for all to authenticated
      using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id)', t);
  end loop;
end $$;
grant delete on table public.history_plays, public.history_forgotten to authenticated;

-- Takes the settings a phone changed and answers with all of them. A change holds when the phone had
-- seen the value it replaces, or else when it is the later one.
create function public.sync_settings(phone uuid, changes jsonb) returns jsonb
language plpgsql security invoker set search_path = '' as $$
declare
  uid uuid := auth.uid();
  now_ms bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
  c jsonb;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  if phone is null or jsonb_typeof(changes) is distinct from 'array' or jsonb_array_length(changes) > 50 then
    raise exception 'bad request' using errcode = '22023';
  end if;
  for c in select value from jsonb_array_elements(changes) loop
    insert into public.user_settings as x (user_id, name, value, stamp, device)
      values (uid, c ->> 'name', c ->> 'value', least((c ->> 'at')::bigint, now_ms), phone)
    on conflict (user_id, name) do update set value = excluded.value, stamp = greatest(excluded.stamp, x.stamp + 1), device = excluded.device, updated_at = now()
      where x.value <> excluded.value and (x.stamp = (c ->> 'base')::bigint or excluded.stamp > x.stamp);
  end loop;
  if (select count(*) from public.user_settings where user_id = uid) > 100 then raise exception 'too many' using errcode = '22023'; end if;
  return jsonb_build_object('settings', coalesce((
    select jsonb_agg(jsonb_build_object('name', name, 'value', value, 'stamp', stamp) order by name) from public.user_settings where user_id = uid), '[]'::jsonb));
end $$;

-- One exchange about what was played. First what the user took out, then this phone's own numbers;
-- those are left aside while the phone hasn't heard of something taken out elsewhere (`behind`),
-- because they may still count it. Answers with what is newer than `known`, without this phone's own.
create function public.sync_history(phone uuid, known bigint, forget jsonb, plays jsonb) returns jsonb
language plpgsql security invoker set search_path = '' as $$
declare
  uid uuid := auth.uid();
  now_ms bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
  head bigint; before bigint; behind boolean; c jsonb; k text; a bigint; n integer;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  if phone is null or known is null or jsonb_typeof(forget) is distinct from 'array' or jsonb_typeof(plays) is distinct from 'array'
    or jsonb_array_length(forget) > 500 or jsonb_array_length(plays) > 500 then
    raise exception 'bad request' using errcode = '22023';
  end if;
  insert into public.history_heads (user_id) values (uid) on conflict do nothing;
  select h.rev into head from public.history_heads h where h.user_id = uid for update; -- one phone at a time
  before := head;
  behind := exists (select 1 from public.history_forgotten f where f.user_id = uid and f.rev > known);

  for c in select value from jsonb_array_elements(forget) loop
    k := coalesce(c ->> 'key', '');
    a := least((c ->> 'at')::bigint, now_ms);
    insert into public.history_forgotten as x (user_id, song_key, at, rev) values (uid, k, a, head + 1)
      on conflict (user_id, song_key) do update set at = excluded.at, rev = excluded.rev where x.at < excluded.at;
    if not found then continue; end if; -- known already
    head := head + 1;
    delete from public.history_plays p where p.user_id = uid and (k = '' or p.song_key = k) and p.last_at <= a;
    update public.history_plays p set plays = 1, rev = head where p.user_id = uid and (k = '' or p.song_key = k); -- played again since
    if k = '' then delete from public.history_forgotten f where f.user_id = uid and f.song_key <> '' and f.at <= a; end if;
  end loop;

  if not behind then
    for c in select value from jsonb_array_elements(plays) loop
      k := c -> 'song' ->> 'key';
      a := least((c ->> 'last')::bigint, now_ms);
      n := (c ->> 'plays')::integer;
      if exists (select 1 from public.history_forgotten f where f.user_id = uid and f.song_key in ('', k) and f.at >= a) then continue; end if;
      insert into public.history_plays as x (user_id, song_key, device, song, plays, last_at, rev)
        values (uid, k, phone, c -> 'song', n, a, head + 1)
      on conflict (user_id, song_key, device) do update
        set plays = greatest(x.plays, excluded.plays), last_at = greatest(x.last_at, excluded.last_at), rev = excluded.rev
        where excluded.plays > x.plays or excluded.last_at > x.last_at;
      if found then head := head + 1; end if;
    end loop;
    -- As on the phone: the 500 songs played last.
    delete from public.history_plays p where p.user_id = uid and p.song_key not in (
      select q.song_key from public.history_plays q where q.user_id = uid group by q.song_key order by max(q.last_at) desc, q.song_key limit 500);
  end if;
  if head > before then update public.history_heads h set rev = head where h.user_id = uid; end if;

  return jsonb_build_object('head', head, 'behind', behind,
    'forgotten', coalesce((select jsonb_agg(jsonb_build_object('key', f.song_key, 'at', f.at)) from public.history_forgotten f
      where f.user_id = uid and f.rev > known), '[]'::jsonb),
    'rows', coalesce((select jsonb_agg(jsonb_build_object('song', r.song || jsonb_build_object('key', r.song_key), 'plays', r.plays, 'last', r.last_at)) from (
      select p.song_key, (array_agg(p.song order by p.last_at desc))[1] as song, sum(p.plays) as plays, max(p.last_at) as last_at
      from public.history_plays p where p.user_id = uid and p.device <> phone
      group by p.song_key having max(p.rev) > known) r), '[]'::jsonb));
end $$;

revoke all on function public.sync_settings(uuid, jsonb), public.sync_history(uuid, bigint, jsonb, jsonb) from public, anon;
grant execute on function public.sync_settings(uuid, jsonb), public.sync_history(uuid, bigint, jsonb, jsonb) to authenticated;
