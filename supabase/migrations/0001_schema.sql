-- Phase 0 — סכימת בסיס
-- מערכת מעקב תזונה מטקסט חופשי. כל הטבלאות ב-schema public.

-- מקור רשומת ארוחה
create type public.meal_source as enum ('text', 'saved', 'barcode');

-- משפחה (קבוצה סגורה)
create table public.families (
  id          uuid primary key default gen_random_uuid(),
  name        text not null,
  created_by  uuid not null references auth.users (id),
  created_at  timestamptz not null default now()
);

-- פרופיל משתמש (1:1 מול auth.users), כולל שיוך משפחה ויעדים יומיים
create table public.profiles (
  id                  uuid primary key references auth.users (id) on delete cascade,
  family_id           uuid references public.families (id) on delete set null,
  display_name        text,
  daily_calorie_goal  integer,
  daily_protein_goal  integer,
  created_at          timestamptz not null default now()
);

-- קודי/קישורי הזמנה למשפחה (חד-פעמי / מוגבל בזמן)
create table public.family_invites (
  code        text primary key,
  family_id   uuid not null references public.families (id) on delete cascade,
  created_by  uuid not null references auth.users (id),
  created_at  timestamptz not null default now(),
  expires_at  timestamptz,
  used_by     uuid references auth.users (id),
  used_at     timestamptz
);

-- רשומת ארוחה. eaten_at נקבע ע"י המשתמש (הזנה באיחור עם שעה מותאמת);
-- הסיכום היומי מתאגד לפי eaten_at.
create table public.meal_entries (
  id              uuid primary key default gen_random_uuid(),
  user_id         uuid not null references auth.users (id) on delete cascade,
  eaten_at        timestamptz not null default now(),
  raw_text        text,
  total_calories  integer not null default 0,
  total_protein_g numeric(6,1) not null default 0,
  source          public.meal_source not null default 'text',
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now()
);
create index meal_entries_user_eaten_idx on public.meal_entries (user_id, eaten_at);

-- פירוט הפריטים מאחורי כל רשומת ארוחה
create table public.meal_entry_items (
  id         uuid primary key default gen_random_uuid(),
  entry_id   uuid not null references public.meal_entries (id) on delete cascade,
  name       text not null,
  quantity   numeric(8,2),
  unit       text,
  calories   integer not null default 0,
  protein_g  numeric(6,1) not null default 0
);
create index meal_entry_items_entry_idx on public.meal_entry_items (entry_id);

-- מנות שמורות. is_shared=true → גלויה לכל בני המשפחה.
create table public.saved_meals (
  id                uuid primary key default gen_random_uuid(),
  owner_id          uuid not null references auth.users (id) on delete cascade,
  family_id         uuid references public.families (id) on delete set null,
  name              text not null,
  is_shared         boolean not null default false,
  calories          integer not null default 0,
  protein_g         numeric(6,1) not null default 0,
  default_quantity  numeric(8,2),
  default_unit      text,
  created_at        timestamptz not null default now(),
  updated_at        timestamptz not null default now()
);
create index saved_meals_owner_idx  on public.saved_meals (owner_id);
create index saved_meals_shared_idx on public.saved_meals (family_id) where is_shared;
