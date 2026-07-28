-- Phase 0 — פונקציות, טריגרים ו-RPCs
-- כל הפונקציות שניגשות לנתונים בין-משתמשים הן SECURITY DEFINER עם search_path קבוע,
-- כדי למנוע רקורסיה ב-RLS ולחסום ניצול search_path.

-- יצירת profile אוטומטית בכל הרשמה חדשה (Google Sign-In וכו')
create function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.profiles (id, display_name)
  values (
    new.id,
    coalesce(new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name')
  )
  on conflict (id) do nothing;
  return new;
end;
$$;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- מזהה המשפחה של המשתמש הנוכחי (משמש במדיניות RLS)
create function public.current_family_id()
returns uuid
language sql
stable
security definer
set search_path = public
as $$
  select family_id from public.profiles where id = auth.uid();
$$;

-- האם משתמש נתון שייך לאותה משפחה כמו המשתמש הנוכחי
create function public.is_same_family(p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.profiles p
    where p.id = p_user
      and p.family_id is not null
      and p.family_id = public.current_family_id()
  );
$$;

-- עדכון updated_at אוטומטי
create function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

create trigger meal_entries_set_updated_at
  before update on public.meal_entries
  for each row execute function public.set_updated_at();

create trigger saved_meals_set_updated_at
  before update on public.saved_meals
  for each row execute function public.set_updated_at();

-- יצירת משפחה חדשה + שיוך היוצר אליה
create function public.create_family(p_name text)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_family_id uuid;
begin
  if auth.uid() is null then
    raise exception 'not authenticated';
  end if;

  insert into public.families (name, created_by)
  values (p_name, auth.uid())
  returning id into v_family_id;

  update public.profiles set family_id = v_family_id where id = auth.uid();
  return v_family_id;
end;
$$;

-- הפקת קוד הזמנה למשפחה של המשתמש הנוכחי
create function public.create_invite(p_ttl interval default interval '7 days')
returns text
language plpgsql
security definer
set search_path = public
as $$
declare
  v_family_id uuid;
  v_code      text;
begin
  v_family_id := public.current_family_id();
  if v_family_id is null then
    raise exception 'user has no family';
  end if;

  v_code := upper(substr(md5(gen_random_uuid()::text), 1, 8));

  insert into public.family_invites (code, family_id, created_by, expires_at)
  values (v_code, v_family_id, auth.uid(), now() + p_ttl);

  return v_code;
end;
$$;

-- מימוש קוד הזמנה → הצטרפות המשתמש הנוכחי למשפחה
create function public.redeem_invite(p_code text)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_inv public.family_invites;
begin
  if auth.uid() is null then
    raise exception 'not authenticated';
  end if;

  select * into v_inv
  from public.family_invites
  where code = upper(p_code)
  for update;

  if v_inv.code is null then
    raise exception 'invalid invite code';
  end if;
  if v_inv.used_by is not null then
    raise exception 'invite already used';
  end if;
  if v_inv.expires_at is not null and v_inv.expires_at < now() then
    raise exception 'invite expired';
  end if;

  update public.profiles set family_id = v_inv.family_id where id = auth.uid();
  update public.family_invites
    set used_by = auth.uid(), used_at = now()
  where code = v_inv.code;

  return v_inv.family_id;
end;
$$;
