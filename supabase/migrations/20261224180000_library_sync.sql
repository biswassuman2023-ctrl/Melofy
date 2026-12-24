-- Stage 5: the user's favourites and playlists, kept the same on all their phones (CLAUDE.md §7.22).
-- The phone's own database stays the library; this is where phones meet.
--
-- Every row belongs to one user. Every change gets the user's next `rev`, so a phone asks only for
-- what is newer than it has seen. What two phones can change separately (a name, whether a song is
-- in a list, its place there) has its own stamp, device and number, so one never overwrites another.

create table public.library_heads (
  user_id uuid primary key references public.accounts (id) on delete cascade,
  rev bigint not null default 0
);

create table public.library_songs (
  user_id uuid not null references public.accounts (id) on delete cascade,
  -- "provider/id at the provider": the same on every phone, unlike Melofy's own song ids.
  song_key text not null check (char_length(song_key) between 3 and 400),
  title text not null check (char_length(title) between 1 and 500),
  artist text check (char_length(artist) <= 500),
  album text check (char_length(album) <= 500),
  artwork_url text check (char_length(artwork_url) <= 2000),
  duration_ms bigint check (duration_ms > 0),
  isrc text check (char_length(isrc) <= 20),
  updated_at timestamptz not null default now(),
  primary key (user_id, song_key)
);

create table public.library_favourites (
  user_id uuid not null references public.accounts (id) on delete cascade,
  song_key text not null,
  present boolean not null, -- false: taken away, which other phones must hear of
  added_at bigint not null,
  stamp bigint not null, device uuid not null, seq bigint not null,
  quiet_for uuid, -- the phone that knows this row already, because it wrote it
  rev bigint not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, song_key),
  foreign key (user_id, song_key) references public.library_songs (user_id, song_key) on delete cascade
);
create index library_favourites_rev on public.library_favourites (user_id, rev);

create table public.library_playlists (
  user_id uuid not null references public.accounts (id) on delete cascade,
  playlist_id text not null check (char_length(playlist_id) between 1 and 100),
  name text not null check (char_length(name) between 1 and 200),
  created_at bigint not null,
  name_stamp bigint not null, name_device uuid not null, name_seq bigint not null,
  deleted boolean not null default false,
  deleted_stamp bigint, deleted_device uuid, deleted_seq bigint,
  quiet_for uuid,
  rev bigint not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, playlist_id)
);
create index library_playlists_rev on public.library_playlists (user_id, rev);

create table public.library_tracks (
  user_id uuid not null references public.accounts (id) on delete cascade,
  playlist_id text not null,
  song_key text not null,
  present boolean not null,
  added_at bigint not null,
  stamp bigint not null, device uuid not null, seq bigint not null,
  -- The place: songs stand in the order of (rank, song_key), compared byte by byte.
  rank text collate "C" not null check (rank ~ '^[0-9a-z]{1,200}$'),
  rank_stamp bigint not null, rank_device uuid not null, rank_seq bigint not null,
  quiet_for uuid,
  rev bigint not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, playlist_id, song_key),
  foreign key (user_id, playlist_id) references public.library_playlists (user_id, playlist_id) on delete cascade,
  foreign key (user_id, song_key) references public.library_songs (user_id, song_key) on delete cascade
);
create index library_tracks_rev on public.library_tracks (user_id, rev);
create index library_tracks_song on public.library_tracks (user_id, song_key);

-- The number of the last push of each phone, so that one that was held up on the way can't undo a newer one.
create table public.library_phones (
  user_id uuid not null references public.library_heads on delete cascade,
  device uuid not null,
  last_turn bigint not null,
  primary key (user_id, device)
);

-- Two locks on every table: rights only for signed-in users, and rows only of their own.
-- Nobody may delete rows: taking something away is a change like any other. Deleting the account does.
do $$
declare t text;
begin
  foreach t in array array['library_heads', 'library_songs', 'library_favourites', 'library_playlists', 'library_tracks', 'library_phones'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on table public.%I from public, anon, authenticated', t);
    execute format('grant select, insert, update on table public.%I to authenticated', t);
    execute format('create policy "Own rows only" on public.%I for all to authenticated
      using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id)', t);
  end loop;
end $$;

-- Helpers, in a schema the web interface doesn't offer.
create schema melofy;
grant usage on schema melofy to authenticated;

-- Whether a phone's change replaces what is there: it had seen all of the row, it wrote this part
-- itself, or (when neither knew of the other) it is the later one by the clock.
create function melofy.wins(seen boolean, was_device uuid, was_stamp bigint, device uuid, stamp bigint)
returns boolean language sql immutable set search_path = '' as $$
  select seen or was_device = device or (stamp, device::text collate "C") > (was_stamp, was_device::text collate "C")
$$;

create function melofy.take_revs(n bigint) returns bigint language sql set search_path = '' as $$
  update public.library_heads set rev = rev + n where user_id = (select auth.uid()) returning rev - n
$$;

create function melofy.song_json(uid uuid, k text) returns jsonb language sql stable set search_path = '' as $$
  select jsonb_strip_nulls(jsonb_build_object('key', song_key, 'title', title, 'artist', artist, 'album', album,
    'artwork', artwork_url, 'duration', duration_ms, 'isrc', isrc))
  from public.library_songs where user_id = uid and song_key = k
$$;

create function melofy.favourite_json(f public.library_favourites) returns jsonb language sql stable set search_path = '' as $$
  select jsonb_build_object('kind', 'favourite', 'rev', f.rev, 'at', f.stamp, 'on', f.present, 'added', f.added_at,
    'song', melofy.song_json(f.user_id, f.song_key))
$$;

create function melofy.playlist_json(p public.library_playlists) returns jsonb language sql stable set search_path = '' as $$
  select jsonb_build_object('kind', 'playlist', 'rev', p.rev, 'at', greatest(p.name_stamp, p.deleted_stamp), 'id', p.playlist_id,
    'name', p.name, 'created', p.created_at, 'deleted', p.deleted)
$$;

create function melofy.track_json(t public.library_tracks) returns jsonb language sql stable set search_path = '' as $$
  select jsonb_build_object('kind', 'track', 'rev', t.rev, 'at', greatest(t.stamp, t.rank_stamp), 'id', t.playlist_id,
    'on', t.present, 'added', t.added_at, 'rank', t.rank, 'song', melofy.song_json(t.user_id, t.song_key))
$$;

create function melofy.save_song(uid uuid, s jsonb) returns text language plpgsql set search_path = '' as $$
begin
  insert into public.library_songs as old (user_id, song_key, title, artist, album, artwork_url, duration_ms, isrc)
  values (uid, s ->> 'key', s ->> 'title', s ->> 'artist', s ->> 'album', s ->> 'artwork', (s ->> 'duration')::bigint, s ->> 'isrc')
  on conflict (user_id, song_key) do update set -- only fills in what wasn't known
    artist = coalesce(old.artist, excluded.artist), album = coalesce(old.album, excluded.album),
    artwork_url = coalesce(old.artwork_url, excluded.artwork_url),
    duration_ms = coalesce(old.duration_ms, excluded.duration_ms), isrc = coalesce(old.isrc, excluded.isrc), updated_at = now()
  where (old.artist is null and excluded.artist is not null) or (old.album is null and excluded.album is not null)
    or (old.artwork_url is null and excluded.artwork_url is not null)
    or (old.duration_ms is null and excluded.duration_ms is not null) or (old.isrc is null and excluded.isrc is not null);
  return s ->> 'key';
end $$;

-- A playlist and all its songs are told to every phone again.
create function melofy.tell_all(uid uuid, pid text) returns void language plpgsql set search_path = '' as $$
declare n bigint; r bigint;
begin
  select count(*) + 1 into n from public.library_tracks where user_id = uid and playlist_id = pid;
  r := melofy.take_revs(n);
  update public.library_playlists set rev = r + 1, quiet_for = null, updated_at = now() where user_id = uid and playlist_id = pid;
  update public.library_tracks t set rev = r + 1 + o.i, quiet_for = null, updated_at = now()
  from (select song_key, row_number() over (order by song_key) as i from public.library_tracks where user_id = uid and playlist_id = pid) o
  where t.user_id = uid and t.playlist_id = pid and t.song_key = o.song_key;
end $$;

-- Takes one phone's changes, all or none. Sending the same ones again changes nothing.
-- Answers with the rows that stood against a change, so that the phone takes them over.
create function public.push_library(phone uuid, turn bigint, changes jsonb) returns jsonb
language plpgsql security invoker set search_path = '' as $$
declare
  uid uuid := auth.uid();
  now_ms bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
  lost jsonb := '[]'::jsonb;
  c jsonb; kind text; at bigint; base bigint; seq bigint; first boolean; pid text; k text; is_on boolean;
  f public.library_favourites; p public.library_playlists; t public.library_tracks;
  seen boolean; a boolean; b boolean; changed boolean; missed boolean;
begin
  if uid is null then raise exception 'not signed in' using errcode = '28000'; end if;
  if phone is null or turn is null or jsonb_typeof(changes) <> 'array' or jsonb_array_length(changes) > 1000 then
    raise exception 'bad request' using errcode = '22023';
  end if;
  insert into public.library_heads (user_id) values (uid) on conflict do nothing;
  perform 1 from public.library_heads where user_id = uid for update; -- one phone at a time, so revs appear in order
  insert into public.library_phones as x (user_id, device, last_turn) values (uid, phone, turn)
    on conflict (user_id, device) do update set last_turn = excluded.last_turn where x.last_turn < excluded.last_turn;
  if not found then raise exception 'arrived late' using errcode = '55000'; end if; -- the phone asks again, with a new number

  for c in select value from jsonb_array_elements(changes) loop
    kind := c ->> 'kind';
    at := least((c ->> 'at')::bigint, now_ms); -- a clock that runs ahead gains nothing
    base := (c ->> 'base')::bigint;
    seq := (c ->> 'seq')::bigint;
    first := coalesce((c ->> 'first')::boolean, false);
    is_on := (c ->> 'on')::boolean;
    pid := c ->> 'id';
    if at is null or base is null or seq is null then raise exception 'bad change' using errcode = '22023'; end if;

    if kind = 'favourite' then
      k := c -> 'song' ->> 'key';
      select * into f from public.library_favourites where user_id = uid and song_key = k;
      if not found then
        if is_on then
          perform melofy.save_song(uid, c -> 'song');
          insert into public.library_favourites values (uid, k, true, (c ->> 'added')::bigint, at, phone, seq, phone, melofy.take_revs(1) + 1);
        end if;
      elsif f.device = phone and f.seq >= seq then null; -- sent before
      elsif melofy.wins(f.rev <= base or f.quiet_for is not distinct from phone, f.device, f.stamp, phone, at) then
        update public.library_favourites x set present = is_on, added_at = coalesce((c ->> 'added')::bigint, x.added_at), stamp = at,
          device = phone, seq = (c ->> 'seq')::bigint, quiet_for = phone, rev = melofy.take_revs(1) + 1, updated_at = now()
        where x.user_id = uid and x.song_key = k;
      else
        lost := lost || melofy.favourite_json(f);
      end if;
      continue;
    end if;

    select * into p from public.library_playlists where user_id = uid and playlist_id = pid;

    if kind = 'playlist' and (c ->> 'deleted')::boolean then
      if p.user_id is null or p.deleted or (p.name_device = phone and seq < p.name_seq) then continue; end if;
      -- Only what this phone had seen is deleted. Something newer from another phone keeps the playlist.
      if (p.rev > base and p.quiet_for is distinct from phone) or exists (
        select 1 from public.library_tracks x where x.user_id = uid and x.playlist_id = pid and x.rev > base and x.quiet_for is distinct from phone
      ) then
        perform melofy.tell_all(uid, pid);
      else
        update public.library_playlists x set deleted = true, deleted_stamp = at, deleted_device = phone,
          deleted_seq = (c ->> 'seq')::bigint, quiet_for = phone, rev = melofy.take_revs(1) + 1, updated_at = now()
        where x.user_id = uid and x.playlist_id = pid;
      end if;
      continue;
    end if;

    if p.deleted then
      if first and at <= p.deleted_stamp then -- an old copy of a playlist that was deleted since
        lost := lost || melofy.playlist_json(p);
        continue;
      elsif p.deleted_device = phone and seq < p.deleted_seq then
        continue; -- arrived late: the same phone deleted it afterwards
      end if;
      -- Changed by a phone that didn't know it was deleted: it comes back, with everything in it.
      update public.library_playlists x set deleted = false where x.user_id = uid and x.playlist_id = pid;
      perform melofy.tell_all(uid, pid);
      select * into p from public.library_playlists where user_id = uid and playlist_id = pid;
    end if;

    if kind = 'playlist' then
      if p.user_id is null then
        insert into public.library_playlists (user_id, playlist_id, name, created_at, name_stamp, name_device, name_seq, quiet_for, rev)
        values (uid, pid, c ->> 'name', (c ->> 'created')::bigint, at, phone, seq, phone, melofy.take_revs(1) + 1);
      elsif p.name_device = phone and p.name_seq >= seq then null;
      elsif melofy.wins(p.rev <= base or p.quiet_for is not distinct from phone, p.name_device, p.name_stamp, phone, at) then
        update public.library_playlists x set name = c ->> 'name', name_stamp = at, name_device = phone,
          name_seq = (c ->> 'seq')::bigint, quiet_for = phone, rev = melofy.take_revs(1) + 1, updated_at = now()
        where x.user_id = uid and x.playlist_id = pid;
      elsif p.name is distinct from c ->> 'name' then
        lost := lost || melofy.playlist_json(p);
      end if;

    elsif kind = 'track' or kind = 'place' then
      if p.user_id is null then raise exception 'no such playlist' using errcode = '23503'; end if;
      k := c -> 'song' ->> 'key';
      select * into t from public.library_tracks where user_id = uid and playlist_id = pid and song_key = k;
      if not found then
        if kind = 'track' and is_on then
          perform melofy.save_song(uid, c -> 'song');
          insert into public.library_tracks values (uid, pid, k, true, (c ->> 'added')::bigint, at, phone, seq,
            c ->> 'rank', at, phone, seq, phone, melofy.take_revs(1) + 1);
        end if;
        continue;
      end if;
      -- Being in the list and the place in it are decided apart. A song put in again brings its place.
      a := kind = 'track' and not (t.device = phone and t.seq >= seq);
      b := (kind = 'place' or is_on) and not (t.rank_device = phone and t.rank_seq >= seq);
      if not a and not b then continue; end if;
      seen := t.rev <= base or t.quiet_for is not distinct from phone;
      missed := not seen; -- then the phone is told the row, whatever comes of its change
      changed := false;
      if a and melofy.wins(seen, t.device, t.stamp, phone, at) then
        t.present := is_on; t.added_at := coalesce((c ->> 'added')::bigint, t.added_at); t.stamp := at; t.device := phone; t.seq := seq;
        changed := true;
      end if;
      if b and melofy.wins(seen, t.rank_device, t.rank_stamp, phone, at) then
        t.rank := c ->> 'rank'; t.rank_stamp := at; t.rank_device := phone; t.rank_seq := seq;
        changed := true;
      end if;
      if changed then
        t.rev := melofy.take_revs(1) + 1;
        update public.library_tracks x set present = t.present, added_at = t.added_at, stamp = t.stamp, device = t.device, seq = t.seq,
          rank = t.rank, rank_stamp = t.rank_stamp, rank_device = t.rank_device, rank_seq = t.rank_seq,
          quiet_for = case when missed then null else phone end, rev = t.rev, updated_at = now()
        where x.user_id = uid and x.playlist_id = pid and x.song_key = k;
      end if;
      if missed then lost := lost || melofy.track_json(t); end if;
    else
      raise exception 'unknown kind' using errcode = '22023';
    end if;
  end loop;
  return jsonb_build_object('lost', lost);
end $$;

-- What is newer than `after`, oldest first, without what this phone wrote itself. One statement, so
-- that rows and head are of the same moment.
create function public.pull_library(phone uuid, after bigint, most integer) returns jsonb
language sql stable security invoker set search_path = '' as $$
  with head as (select coalesce((select h.rev from public.library_heads h where h.user_id = (select auth.uid())), 0) as rev),
  wanted as (
    (select f.rev, melofy.favourite_json(f) as row from public.library_favourites f
      where f.user_id = (select auth.uid()) and f.rev > after and f.quiet_for is distinct from phone order by f.rev limit least(most, 1000))
    union all
    (select p.rev, melofy.playlist_json(p) from public.library_playlists p
      where p.user_id = (select auth.uid()) and p.rev > after and p.quiet_for is distinct from phone order by p.rev limit least(most, 1000))
    union all
    (select t.rev, melofy.track_json(t) from public.library_tracks t
      where t.user_id = (select auth.uid()) and t.rev > after and t.quiet_for is distinct from phone order by t.rev limit least(most, 1000))
  ),
  page as (select w.rev, w.row from wanted w order by w.rev limit least(most, 1000)),
  counted as (select count(*) as n, max(rev) as last, coalesce(jsonb_agg(page.row order by page.rev), '[]'::jsonb) as rows from page)
  select jsonb_build_object('head', head.rev, 'rows', counted.rows,
    'more', counted.n >= least(most, 1000),
    'next', case when counted.n >= least(most, 1000) then counted.last else head.rev end)
  from head, counted
$$;

revoke all on all functions in schema melofy from public;
grant execute on all functions in schema melofy to authenticated;
revoke all on function public.push_library(uuid, bigint, jsonb), public.pull_library(uuid, bigint, integer) from public, anon;
grant execute on function public.push_library(uuid, bigint, jsonb), public.pull_library(uuid, bigint, integer) to authenticated;
