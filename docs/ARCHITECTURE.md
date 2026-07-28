# איפיון ארכיטקטורה — מערכת מעקב תזונה מטקסט חופשי

## רקע ומטרה

מערכת שמאפשרת לרשום מה אכלת **במילים חופשיות בעברית** ("אכלתי 2 ביצים וחצי אבוקדו"),
והמערכת מחשבת אוטומטית **קלוריות וחלבון**, שומרת את הנתונים לאורך היום ומיום ליום, ומציגה
**כמה נצרך וכמה נשאר ליעד היומי**. הצורך המרכזי: זמינות גבוהה מאוד (אפליקציה + ווידג'ט לשעון
אנדרואיד) וריבוי משתמשים במשפחה, כל אחד עם יעדים ואוכל משלו, עם **מנות קבועות שניתן לשתף** בין
בני המשפחה.

## החלטות יסוד

| נושא | החלטה |
|------|-------|
| מנוע חישוב תזונה | **Claude API** — פענוח טקסט חופשי בעברית → JSON מובנה |
| פלטפורמה | **אנדרואיד נייטיב (Kotlin + Jetpack Compose)** + **Wear OS** לשעון |
| אחסון וסנכרון | **Supabase** (Postgres + Auth + Row Level Security + Edge Functions) |
| ערכים נמדדים | קלוריות + חלבון (מבנה מוכן להרחבה לפחמימות/שומן בעתיד) |
| משתמשים | משפחה סגורה, פרופיל+יעדים לכל אחד, ספריית מנות משותפת |

## ארכיטקטורה כללית

```
┌─────────────────┐     ┌──────────────────────┐     ┌──────────────┐
│  אפליקציית טלפון │────▶│  Supabase            │────▶│  Claude API  │
│  (Kotlin/Compose)│◀────│  - Auth              │     │ (parse-meal) │
└────────┬────────┘     │  - Postgres + RLS    │     └──────────────┘
         │ Data Layer   │  - Edge Functions    │
         ▼              │  - Realtime          │
┌─────────────────┐     └──────────────────────┘
│  שעון Wear OS    │
│  Tile + Compl.   │
└─────────────────┘
```

**עקרונות:**
- הטלפון הוא ה-source of truth מול Supabase. השעון מקבל נתונים דרך **Wear Data Layer API**
  (וגם יכול לפעול עצמאית מול Supabase כשיש קישוריות).
- **מפתח Claude API לעולם לא נמצא באפליקציה** — הקריאה ל-Claude עוברת דרך Supabase Edge Function
  (`parse-meal`), שמחזיק את המפתח בצד שרת.

## מנוע התזונה (זרימת פענוח)

1. המשתמש מקליד טקסט חופשי בעברית (או מכתיב בקול בשעון).
2. האפליקציה שולחת ל-Edge Function `parse-meal`.
3. ה-Function קורא ל-**Claude** עם system prompt + **tool schema** שמכריח פלט מובנה:

```json
{
  "items": [
    {"name": "ביצה", "quantity": 2, "unit": "יחידה", "calories": 156, "protein_g": 13, "confidence": 0.9}
  ],
  "total_calories": 276,
  "total_protein_g": 15,
  "notes": "..."
}
```

4. האפליקציה מציגה **תצוגה מקדימה ניתנת לעריכה** — המשתמש יכול לתקן כמות/ערכים לפני שמירה
   (קריטי לדיוק).
5. באישור — נשמר ל-`meal_entries` + `meal_entry_items`.

## מודל נתונים (Postgres / Supabase)

- **`families`** — `(id, name, created_by)`. הקבוצה הסגורה.
- **`profiles`** — `(id → auth.users, family_id, display_name, daily_calorie_goal, daily_protein_goal)`.
- **`user_goals`** *(אופציונלי, Phase 3)* — `(user_id, effective_date, calorie_goal, protein_goal)`
  להיסטוריית יעדים כדי שגרפים לאחור יהיו מדויקים.
- **`meal_entries`** — `(id, user_id, eaten_at timestamptz, raw_text, total_calories, total_protein_g,
  source enum['text','saved','barcode'], created_at)`.
  - **`eaten_at` נקבע ע"י המשתמש** (date+time picker) → מאפשר הזנה באיחור עם שעה נכונה.
    הסיכום היומי מתאגד לפי `eaten_at`, לא לפי זמן ההזנה.
- **`meal_entry_items`** — `(id, entry_id, name, quantity, unit, calories, protein_g)`.
  הפירוט מאחורי כל רשומה.
- **`saved_meals`** — `(id, owner_id, family_id, name, is_shared bool, calories, protein_g,
  default_quantity, default_unit)`.
  - מנה קבועה. `is_shared = true` → מופיעה אצל כל בני המשפחה.
- **`meal_barcodes`** *(Phase 5)* — `(id, saved_meal_id, barcode_value)`.

### Row Level Security (RLS)

- `meal_entries` / `meal_entry_items`: משתמש רואה רק את שלו (`user_id = auth.uid()`).
- `saved_meals`: גלוי אם `owner_id = auth.uid()` **או**
  (`is_shared AND family_id = מזהה המשפחה של המשתמש`).
- `profiles`: קריאה לבני אותה משפחה, עריכה רק לעצמי.

## פירוט פיצ'רים

- **הזנת ארוחה בטקסט חופשי** → פענוח AI → תצוגה מקדימה לעריכה → שמירה. *(ליבה)*
- **סיכום יומי + יעד**: קלוריות/חלבון שנצרכו מול יעד, וכמה נשאר. טבלה יומית בסגנון גיליון. *(ליבה)*
- **הזנה באיחור עם שעה מותאמת** — דרך `eaten_at`. *(ליבה)*
- **מנות שמורות + הוספה בלחיצת כפתור** — רשימת `saved_meals`, tap אחד ליומן. *(Phase 2)*
- **שיתוף מנות קבועות** — toggle "שתף עם המשפחה" (`is_shared`), מופיע אצל כולם. *(Phase 2)*
- **גרפים** — התקדמות יומית מול יעד (progress rings), מגמות שבועיות/חודשיות (line/bar).
  ספרייה: Vico (Compose) או MPAndroidChart. *(Phase 3)*
- **ייצוא Excel** — הנתונים חיים ב-Postgres; ייצוא `.xlsx` לפי יום/טווח דרך Edge Function. *(Phase 3)*
- **ווידג'ט שעון** — Wear OS **Tile** מציג קלוריות/חלבון שנצרכו מול יעד + כמה נשאר (progress arcs),
  ו-**Complication** לשעון (קלוריות שנותרו). הזנה מהירה בקול/מנה שמורה מהשעון. *(Phase 4)*
- **ברקוד — יצירה וסריקה** — הקצאת ברקוד/QR למנה שמורה, סריקה במצלמה (ML Kit / ZXing) → הוספה
  בלחיצה. בעתיד: סריקת מוצרים מסחריים דרך Open Food Facts. *(Phase 5, אחרון)*

## תוכנית בנייה מדורגת (Milestones)

- **Phase 0 — תשתית:** פרויקט Supabase, Auth, סכימה + RLS, הקמת משפחה והזמנת חברים.
  שלד אפליקציית Android (Compose + Supabase SDK).
- **Phase 1 — ליבה:** הזנת טקסט חופשי → Edge Function `parse-meal` → Claude → תצוגה מקדימה → שמירה.
  מסך יומי עם סיכום מול יעד. הגדרת יעדים. הזנה באיחור עם שעה.
- **Phase 2 — מנות שמורות:** שמירת מנה, הוספה בלחיצה, שיתוף עם המשפחה.
- **Phase 3 — גרפים + ייצוא:** תרשימי מגמה/התקדמות, ייצוא `.xlsx`.
- **Phase 4 — שעון:** Wear OS Tile + Complication + סנכרון Data Layer + הזנה מהירה מהשעון.
- **Phase 5 — ברקוד:** יצירה וסריקה של מנות קבועות.

## סטאק טכני

- **טלפון:** Kotlin, Jetpack Compose, `supabase-kt` SDK, ML Kit (Phase 5), ספריית גרפים (Vico).
- **שעון:** Kotlin, Compose for Wear OS, Tiles API, Complications API, Wearable Data Layer.
- **צד שרת:** Supabase (Postgres, Auth, RLS, Edge Functions ב-TypeScript/Deno, Realtime).
- **AI:** Claude API עם tool use ל-JSON מובנה (המפתח בסביבת ה-Edge Function בלבד).

## אימות (Verification)

מכיוון שזו מערכת חדשה, האימות מדורג לפי phase:

- **Phase 0:** יצירת משתמש דרך Auth; בדיקת RLS ב-SQL (משתמש א' לא רואה נתוני משתמש ב').
- **Phase 1:** קלט "2 ביצים וכוס חלב" → `parse-meal` מחזיר קלוריות/חלבון סבירים; שמירה ובדיקה
  שהסיכום היומי מתעדכן; הזנה עם `eaten_at` של אתמול → מתאגדת ליום הנכון.
- **Phase 2:** שמירת מנה, הוספה בלחיצה; שיתוף מנה → מופיעה אצל בן משפחה אחר (ולא אצל משפחה אחרת).
- **Phase 3:** גרף שבועי תואם לנתונים; קובץ `.xlsx` שמיוצא נפתח עם השורות הנכונות.
- **Phase 4:** ה-Tile בשעון מציג את אותם נתונים כמו הטלפון ומתעדכן אחרי הזנה.
- **Phase 5:** יצירת ברקוד למנה, סריקה → הרשומה נוספת נכון.

## הערות ופתיחים

- **דיוק ה-AI:** תצוגה מקדימה ניתנת לעריכה היא הרשת ביטחון. בעתיד אפשר לגבות בערכי מאגר
  (Open Food Facts / משרד הבריאות) למנות נפוצות — לא נדרש ל-MVP.
- **עלות Claude:** קריאה קטנה לכל ארוחה; ניתן להשתמש במודל מהיר וזול לפענוח.
- **הרחבה עתידית:** המבנה תומך בהוספת פחמימות/שומן/מים בעמודות נוספות ובהיסטוריית יעדים ללא שינוי
  ארכיטקטוני.
