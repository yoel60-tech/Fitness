# Supabase — הקמה (Phase 0)

תשתית מסד הנתונים למערכת מעקב התזונה: סכימה, פונקציות משפחה/הזמנות, ומדיניות RLS.

## מבנה

```
supabase/
  migrations/
    0001_schema.sql      -- טבלאות, enum, אינדקסים
    0002_functions.sql   -- טריגרים + RPCs (create_family, create_invite, redeem_invite)
    0003_rls.sql         -- הפעלת RLS + policies + grants
```

## דרישות מקדימות

- חשבון Supabase ופרויקט חדש.
- [Supabase CLI](https://supabase.com/docs/guides/cli) מותקן.

## הרצת המיגרציות

```bash
supabase link --project-ref <PROJECT_REF>
supabase db push
```

(או להריץ את שלושת קובצי ה-SQL לפי הסדר דרך SQL Editor בדשבורד.)

## הגדרת Google Sign-In

מוגדר בדשבורד (לא ב-SQL):

1. **Authentication → Providers → Google** → הפעלה.
2. להזין `Client ID` ו-`Client Secret` מ-Google Cloud Console (OAuth consent + credentials).
3. להוסיף את ה-redirect URL של Supabase ל-Authorized redirect URIs ב-Google.
4. באפליקציית אנדרואיד: להשתמש ב-Google Sign-In ולהעביר את ה-`id_token` ל-`signInWithIdToken`.

בכל הרשמה חדשה, הטריגר `handle_new_user` יוצר אוטומטית שורת `profiles`.

## זרימת משפחה (RPCs)

```sql
-- משתמש ראשון יוצר משפחה:
select public.create_family('משפחת כהן');

-- חבר קיים מפיק קוד הזמנה (ברירת מחדל: תוקף 7 ימים):
select public.create_invite();

-- חבר חדש מממש קוד ומצטרף:
select public.redeem_invite('A1B2C3D4');
```

## אימות RLS (Verification)

לוודא ש-RLS עובד — משתמש אחד לא רואה נתוני משתמש ממשפחה אחרת, ובני אותה משפחה כן רואים זה
את זה. הרצה מ-SQL Editor עם החלפת ה-JWT/`role`, או דרך שני משתמשי בדיקה מהאפליקציה:

- שני משתמשים באותה משפחה → כל אחד רואה את `meal_entries` של השני (קריאה), אך לא יכול לערוך/למחוק
  את של השני.
- משתמש ממשפחה אחרת → לא רואה כלל את הרשומות.
- `saved_meals` עם `is_shared = false` → גלוי רק לבעלים; עם `is_shared = true` → גלוי לכל
  בני המשפחה.
- `redeem_invite` עם קוד שפג/נוצל → נכשל עם שגיאה מתאימה.

## הבא בתור (Phase 1)

- Edge Function `parse-meal` (Claude, כולל מצב `needs_clarification`) — מפתח ה-API בסביבת ה-Function בלבד.
- שלד אפליקציית Android (Compose + `supabase-kt` + Room למטמון אופליין).
