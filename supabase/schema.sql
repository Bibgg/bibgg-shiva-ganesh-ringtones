-- Bibgg Bhakti Ringtones catalogue and play counter.
create table if not exists public.ringtones (
  id text primary key,
  title text not null,
  category text not null check (category in ('गणेश जी', 'शिव जी')),
  mood text not null default 'भक्ति',
  duration_sec integer not null default 25 check (duration_sec > 0),
  audio_url text not null,
  tone_type text not null default 'Ringtone',
  plays_count integer not null default 0 check (plays_count >= 0),
  created_at timestamptz not null default now()
);
alter table public.ringtones enable row level security;
drop policy if exists "Allow public read access to ringtones" on public.ringtones;
create policy "Allow public read access to ringtones" on public.ringtones
  for select to anon, authenticated using (true);
grant select on public.ringtones to anon, authenticated;
create or replace function public.increment_play_count(ringtone_id text)
returns void language sql security definer set search_path = public
as $$ update public.ringtones set plays_count = plays_count + 1 where id = ringtone_id; $$;
revoke all on function public.increment_play_count(text) from public;
grant execute on function public.increment_play_count(text) to anon, authenticated;
do $$
begin
  if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime'
    and schemaname = 'public' and tablename = 'ringtones') then
    alter publication supabase_realtime add table public.ringtones;
  end if;
end $$;
