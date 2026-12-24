-- Two made-up users with settings and a history each. Run it in the project's SQL editor: it says
-- "Settings and history are isolated", or stops at the first rule that is broken. Everything is rolled back.
begin;

insert into auth.users (id, email) values
  ('00000000-0000-4000-8000-00000000000a', 'a@melofy.test'), ('00000000-0000-4000-8000-00000000000b', 'b@melofy.test');

do $$
declare t text;
begin
  foreach t in array array['user_settings', 'history_heads', 'history_plays', 'history_forgotten'] loop
    assert (select relrowsecurity from pg_class where oid = ('public.' || t)::regclass), t || ': row level security is on';
    assert not has_table_privilege('anon', 'public.' || t, 'select,insert,update,delete'), t || ': closed when signed out';
  end loop;
  assert not has_table_privilege('authenticated', 'public.user_settings', 'delete'), 'nobody deletes settings';
  assert not has_function_privilege('anon', 'public.sync_settings(uuid, jsonb)', 'execute'), 'settings are closed when signed out';
  assert not has_function_privilege('anon', 'public.sync_history(uuid, bigint, jsonb, jsonb)', 'execute'), 'history is closed when signed out';
end $$;

set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-00000000000a","role":"authenticated"}', true);
do $$
declare
  one constant uuid := '00000000-0000-4000-8000-0000000000d1'; two constant uuid := '00000000-0000-4000-8000-0000000000d2';
  answer jsonb; head bigint;
  plays constant jsonb := '[{"song":{"key":"youtube/a","title":"Song of A"},"plays":3,"last":100},{"song":{"key":"youtube/b","title":"Other"},"plays":1,"last":200}]';
begin
  answer := public.sync_settings(one, '[{"name":"theme","value":"DARK","at":10,"base":0}]');
  answer := public.sync_settings(two, '[{"name":"theme","value":"LIGHT","at":5,"base":0}]');
  assert answer -> 'settings' -> 0 ->> 'value' = 'DARK', 'an older change made without seeing the newer one loses';
  answer := public.sync_settings(two, '[{"name":"theme","value":"LIGHT","at":5,"base":10}]');
  assert answer -> 'settings' -> 0 ->> 'value' = 'LIGHT', 'a change made after seeing the value holds, whatever the clock says';

  answer := public.sync_history(one, 0, '[]', plays);
  assert jsonb_array_length(answer -> 'rows') = 0, 'a phone is not told its own plays';
  answer := public.sync_history(one, 0, '[]', plays);
  answer := public.sync_history(two, 0, '[]', '[{"song":{"key":"youtube/a","title":"Song of A"},"plays":2,"last":50}]');
  assert jsonb_array_length(answer -> 'rows') = 2, 'another phone of A gets both songs';
  assert (select sum(p.plays) from public.history_plays p where p.song_key = 'youtube/a') = 5, 'sending twice counts once, phones add up';
  head := (answer ->> 'head')::bigint;
  answer := public.sync_history(two, head, '[{"key":"","at":150}]', '[]');
  assert (select count(*) from public.history_plays) = 1, 'clearing takes what was played until then';
  answer := public.sync_history(one, head, '[]', plays);
  assert (answer ->> 'behind')::boolean and jsonb_array_length(answer -> 'forgotten') = 1, 'the other phone hears of it first';
  answer := public.sync_history(one, (answer ->> 'head')::bigint, '[]', plays);
  assert (select count(*) from public.history_plays) = 1, 'and what was cleared does not come back';
end $$;

select set_config('request.jwt.claims', '{"sub":"00000000-0000-4000-8000-00000000000b","role":"authenticated"}', true);
do $$
declare t text; n bigint; answer jsonb;
begin
  answer := public.sync_settings('00000000-0000-4000-8000-0000000000d3', '[]');
  assert jsonb_array_length(answer -> 'settings') = 0, 'B gets no settings of A';
  answer := public.sync_history('00000000-0000-4000-8000-0000000000d3', 0, '[{"key":"","at":999}]', '[]');
  assert jsonb_array_length(answer -> 'rows') = 0, 'B gets nothing A played';
  foreach t in array array['user_settings', 'history_heads', 'history_plays', 'history_forgotten'] loop
    execute format('select count(*) from public.%I where user_id <> auth.uid()', t) into n;
    assert n = 0, t || ': B reads a row of A';
    execute format('update public.%I set user_id = user_id where user_id <> auth.uid()', t);
    get diagnostics n = row_count;
    assert n = 0, t || ': B changes a row of A';
  end loop;
  delete from public.history_plays;
  get diagnostics n = row_count;
  assert n = 0, 'B deletes what A played';
  begin
    insert into public.user_settings (user_id, name, value, stamp, device) values ('00000000-0000-4000-8000-00000000000a', 'x', 'x', 1, '00000000-0000-4000-8000-0000000000d3');
    raise exception 'BROKEN: B writes a setting of A';
  exception when insufficient_privilege then null;
  end;
end $$;

reset role;
do $$
begin
  assert (select count(*) from public.history_plays) = 1, 'B clearing left the history of A alone';
  delete from auth.users where id = '00000000-0000-4000-8000-00000000000a';
  assert not exists (select 1 from public.user_settings where user_id = '00000000-0000-4000-8000-00000000000a'), 'settings go with the account';
  assert not exists (select 1 from public.history_plays where user_id = '00000000-0000-4000-8000-00000000000a'), 'the history goes with the account';
  assert not exists (select 1 from public.history_forgotten where user_id = '00000000-0000-4000-8000-00000000000a'), 'all of it';
end $$;

select 'Settings and history are isolated' as result;
rollback;
