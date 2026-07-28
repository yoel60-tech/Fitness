-- Phase 0 — Row Level Security
-- עיקרון: קריאה פתוחה בתוך המשפחה (פרטיות אינה מגבלה), כתיבה/עריכה/מחיקה רק לבעלים.

alter table public.families        enable row level security;
alter table public.profiles        enable row level security;
alter table public.family_invites  enable row level security;
alter table public.meal_entries    enable row level security;
alter table public.meal_entry_items enable row level security;
alter table public.saved_meals     enable row level security;

-- families: חברי המשפחה רואים אותה; רק היוצר מעדכן.
-- (יצירה נעשית דרך create_family שהיא SECURITY DEFINER)
create policy families_select on public.families
  for select to authenticated
  using (id = public.current_family_id());

create policy families_update on public.families
  for update to authenticated
  using (created_by = auth.uid())
  with check (created_by = auth.uid());

-- profiles: קריאה לעצמי או לבני אותה משפחה; עדכון/יצירה רק לעצמי.
create policy profiles_select on public.profiles
  for select to authenticated
  using (id = auth.uid() or family_id = public.current_family_id());

create policy profiles_insert on public.profiles
  for insert to authenticated
  with check (id = auth.uid());

create policy profiles_update on public.profiles
  for update to authenticated
  using (id = auth.uid())
  with check (id = auth.uid());

-- family_invites: חברי המשפחה רואים את ההזמנות של משפחתם.
-- (יצירה ומימוש נעשים דרך create_invite / redeem_invite שהן SECURITY DEFINER)
create policy invites_select on public.family_invites
  for select to authenticated
  using (family_id = public.current_family_id());

-- meal_entries: קריאה לבעלים או לבני המשפחה; כתיבה/עריכה/מחיקה רק לבעלים.
create policy meal_entries_select on public.meal_entries
  for select to authenticated
  using (user_id = auth.uid() or public.is_same_family(user_id));

create policy meal_entries_insert on public.meal_entries
  for insert to authenticated
  with check (user_id = auth.uid());

create policy meal_entries_update on public.meal_entries
  for update to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid());

create policy meal_entries_delete on public.meal_entries
  for delete to authenticated
  using (user_id = auth.uid());

-- meal_entry_items: נגזר מהרשומה האב.
create policy meal_entry_items_select on public.meal_entry_items
  for select to authenticated
  using (exists (
    select 1 from public.meal_entries e
    where e.id = entry_id
      and (e.user_id = auth.uid() or public.is_same_family(e.user_id))
  ));

create policy meal_entry_items_write on public.meal_entry_items
  for all to authenticated
  using (exists (
    select 1 from public.meal_entries e
    where e.id = entry_id and e.user_id = auth.uid()
  ))
  with check (exists (
    select 1 from public.meal_entries e
    where e.id = entry_id and e.user_id = auth.uid()
  ));

-- saved_meals: גלוי לבעלים או אם משותף באותה משפחה; עריכה/מחיקה רק לבעלים.
create policy saved_meals_select on public.saved_meals
  for select to authenticated
  using (
    owner_id = auth.uid()
    or (is_shared and family_id = public.current_family_id())
  );

create policy saved_meals_insert on public.saved_meals
  for insert to authenticated
  with check (owner_id = auth.uid());

create policy saved_meals_update on public.saved_meals
  for update to authenticated
  using (owner_id = auth.uid())
  with check (owner_id = auth.uid());

create policy saved_meals_delete on public.saved_meals
  for delete to authenticated
  using (owner_id = auth.uid());

-- הרשאות בסיס לתפקיד authenticated (RLS מסנן שורות; grants מאפשרים גישה לטבלה).
grant usage on schema public to authenticated;
grant select, insert, update, delete on all tables in schema public to authenticated;
grant execute on all functions in schema public to authenticated;
