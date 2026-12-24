-- Two made-up users with a library each. Run it in the project's SQL editor: it says "Libraries are
-- isolated", or stops at the first rule that is broken. Everything is rolled back.
begin;

insert into auth.users (id, email) values
  ('00000000-0000-4000-8000-00000000000a', 'a@melofy.test'), ('00000000-0000-4000-8000-00000000000b', 'b@melofy.test');

do $$
declare t text;
begin
  foreach t in array array['library_heads', 'library_songs', 'library_favourites', 'library_playlists', 'library_tracks', 'library_phones'] loop
    assert (select relrowsecurity from pg_class where oid = ('public.' || t)::regclass), t || ': row level security is on';
    assert not has_table_privilege('anon', 'public.' || t, 'select,insert,update,delete'), t || ': closed when signed out';
    assert not has_table_privilege('authenticated', 'public.' || t, 'delete'), t || ': nobody deletes rows';
  end loop;
  assert not has_function_privilege('anon', 'public.push_library(uuid, bigint, jsonb)', 'execute'), 'push is closed when signed out';
  assert not has_function_privilege('anon', 'public.pull_library(uuid, bigint, integer)', 'execute'), 'pull is closed when signed out';
end $$;

set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-00000000000a","role":"authenticated"}', true);
do $$
declare answer jsonb;
begin
  perform public.push_library('00000000-0000-4000-8000-0000000000d1', 1, '[
    {"kind":"playlist","at":1,"base":0,"seq":1,"id":"shared-id","name":"Of A","created":1},
    {"kind":"favourite","at":1,"base":0,"seq":2,"on":true,"added":1,"song":{"key":"youtube/a","title":"Song of A"}},
    {"kind":"track","at":1,"base":0,"seq":3,"id":"shared-id","on":true,"added":1,"rank":"5","song":{"key":"youtube/a","title":"Song of A"}}]');
  answer := public.pull_library('00000000-0000-4000-8000-0000000000d2', 0, 100);
  assert jsonb_array_length(answer -> 'rows') = 3, 'another phone of A gets all of it';
  answer := public.pull_library('00000000-0000-4000-8000-0000000000d1', 0, 100);
  assert jsonb_array_length(answer -> 'rows') = 0 and (answer ->> 'head')::int = 3, 'the phone that wrote it is not told again';
end $$;

select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-00000000000b","role":"authenticated"}', true);
do $$
declare t text; n bigint;
begin
  assert jsonb_array_length(public.pull_library('00000000-0000-4000-8000-0000000000d3', 0, 100) -> 'rows') = 0, 'B gets nothing of A';
  -- The same playlist id is another playlist for B.
  perform public.push_library('00000000-0000-4000-8000-0000000000d3', 1,
    '[{"kind":"playlist","at":2,"base":0,"seq":1,"id":"shared-id","name":"Of B","created":2},{"kind":"playlist","at":3,"base":0,"seq":2,"id":"shared-id","deleted":true}]');
  foreach t in array array['library_heads', 'library_songs', 'library_favourites', 'library_playlists', 'library_tracks', 'library_phones'] loop
    execute format('select count(*) from public.%I where user_id <> auth.uid()', t) into n;
    assert n = 0, t || ': B reads a row of A';
    execute format('update public.%I set user_id = user_id where user_id <> auth.uid()', t);
    get diagnostics n = row_count;
    assert n = 0, t || ': B changes a row of A';
  end loop;
  begin
    insert into public.library_songs (user_id, song_key, title) values ('00000000-0000-4000-8000-00000000000a', 'youtube/x', 'x');
    raise exception 'BROKEN: B writes into the library of A';
  exception when insufficient_privilege then null;
  end;
  begin
    update public.library_playlists set user_id = '00000000-0000-4000-8000-00000000000a';
    raise exception 'BROKEN: B gives a row to A';
  exception when insufficient_privilege then null;
  end;
end $$;

reset role;
do $$
begin
  assert (select name from public.library_playlists where user_id = '00000000-0000-4000-8000-00000000000a' and not deleted) = 'Of A', 'A is untouched';
  delete from auth.users where id = '00000000-0000-4000-8000-00000000000a';
  assert not exists (select from public.library_songs where user_id = '00000000-0000-4000-8000-00000000000a')
    and not exists (select from public.library_tracks where user_id = '00000000-0000-4000-8000-00000000000a')
    and not exists (select from public.library_playlists where user_id = '00000000-0000-4000-8000-00000000000a')
    and not exists (select from public.library_favourites where user_id = '00000000-0000-4000-8000-00000000000a')
    and not exists (select from public.library_phones where user_id = '00000000-0000-4000-8000-00000000000a')
    and not exists (select from public.library_heads where user_id = '00000000-0000-4000-8000-00000000000a'), 'the library goes with the account';
  assert (select count(*) from public.library_playlists where user_id = '00000000-0000-4000-8000-00000000000b') = 1, 'and only with that one';
end $$;

rollback;
select 'Libraries are isolated' as result;
