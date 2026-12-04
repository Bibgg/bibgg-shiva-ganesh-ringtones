-- Supabase SQL Schema for Bibgg Ganesh & Shiva Ringtones App
create table if not exists public.ringtones (
  id text primary key,
  title text not null,
  category text not null check (category in ('गणेश जी', 'शिव जी')),
  mood text,
  duration_sec integer not null default 25,
  audio_url text not null,
  tone_type text default 'Ringtone',
  plays_count integer not null default 0,
  created_at timestamptz not null default now()
);

-- Enable Row Level Security and allow public read access for ringtone catalog
alter table public.ringtones enable row level security;

create policy "Allow public read access to ringtones"
  on public.ringtones
  for select
  using (true);
