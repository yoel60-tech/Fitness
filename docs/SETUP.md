# מדריך הגדרה — מהאפס עד אפליקציה עובדת

המדריך מסודר לפי סדר ביצוע. כל שלב תלוי בקודמו.

---

## מה צריך להתקין מראש

| כלי | למה |
|-----|-----|
| [Android Studio](https://developer.android.com/studio) (Ladybug ואילך) | בניית האפליקציה |
| [Supabase CLI](https://supabase.com/docs/guides/cli) | הרצת מיגרציות ופריסת Edge Functions |
| חשבון [Supabase](https://supabase.com) | מסד הנתונים והאימות |
| חשבון [Google Cloud](https://console.cloud.google.com) | OAuth להתחברות |
| מפתח [Claude API](https://console.anthropic.com) | מנוע פענוח הטקסט |

---

## שלב 1 — פרויקט Supabase והסכימה

1. פתח פרויקט חדש ב-Supabase. שמור את **Project URL** ואת **anon key**
   (Settings → API) — נצטרך אותם בשלב 4.
2. הרץ את המיגרציות:

```bash
supabase link --project-ref <PROJECT_REF>
supabase db push
```

זה יוצר את הטבלאות (`families`, `profiles`, `family_invites`, `meal_entries`,
`meal_entry_items`, `saved_meals`), את פונקציות המשפחה ואת מדיניות ה-RLS.

> אם אתה מעדיף בלי CLI: הדבק את שלושת הקבצים שב-`supabase/migrations/` לפי הסדר
> ב-SQL Editor בדשבורד.

---

## שלב 2 — Google Sign-In

**ב-Google Cloud Console:**

1. APIs & Services → OAuth consent screen → הגדר אפליקציה (External, מספיק Testing).
2. Credentials → Create Credentials → **OAuth client ID → Web application**.
   שמור את ה-**Client ID** — זה ה-`GOOGLE_WEB_CLIENT_ID`.
   ב-Authorized redirect URIs הוסף:
   `https://<PROJECT_REF>.supabase.co/auth/v1/callback`
3. Create Credentials → **OAuth client ID → Android**:
   - Package name: `com.fitness.app`
   - SHA-1: הרץ `./gradlew signingReport` וקח את ה-SHA1 של `debug`.

**ב-Supabase:** Authentication → Providers → **Google** → הפעל, והדבק את
ה-Client ID וה-Client Secret של ה-**Web** client.

> חשוב: האפליקציה שולחת ל-Supabase את ה-Client ID של ה-Web client, לא של ה-Android.
> ה-Android client רק מאפשר ל-Google לזהות את החתימה של ה-APK.

---

## שלב 3 — פריסת ה-Edge Functions

```bash
# המפתח נשמר בצד שרת בלבד — הוא לעולם לא מגיע לאפליקציה
supabase secrets set ANTHROPIC_API_KEY=sk-ant-...

supabase functions deploy parse-meal
supabase functions deploy export-xlsx
```

הגדרות אופציונליות (יש ברירות מחדל):

```bash
supabase secrets set CLAUDE_MODEL=claude-opus-5   # ברירת מחדל
supabase secrets set CLAUDE_EFFORT=medium         # low | medium | high | xhigh | max
```

בדיקה מהירה שהפונקציה חיה:

```bash
curl -X POST 'https://<PROJECT_REF>.supabase.co/functions/v1/parse-meal' \
  -H "Authorization: Bearer <ANON_KEY>" \
  -H 'Content-Type: application/json' \
  -d '{"text":"2 ביצים וכוס חלב"}'
```

תשובה תקינה נראית כך:

```json
{"status":"parsed","items":[{"name":"ביצה","quantity":2,...}],
 "total_calories":276,"total_protein_g":20.6,"low_confidence":false}
```

---

## שלב 4 — הגדרת האפליקציה

צור `local.properties` בשורש הפרויקט (הקובץ ב-`.gitignore`, לא נכנס ל-git):

```properties
sdk.dir=/Users/<אתה>/Library/Android/sdk

SUPABASE_URL=https://<PROJECT_REF>.supabase.co
SUPABASE_ANON_KEY=<ANON_KEY>
GOOGLE_WEB_CLIENT_ID=<WEB_CLIENT_ID>.apps.googleusercontent.com
```

יש קובץ דוגמה: `local.properties.example`.

---

## שלב 5 — בנייה והרצה

```bash
./gradlew :app:assembleDebug     # טלפון
./gradlew :wear:assembleDebug    # שעון
```

או פשוט לפתוח את התיקייה ב-Android Studio ולבחור את ה-configuration `app`.

**התקנה על השעון:** חבר את השעון (Wear OS → Developer options → ADB debugging /
Debug over Wi-Fi), ואז `./gradlew :wear:installDebug`.

**הוספת הווידג'ט:** בשעון — החלק שמאלה משעון הבית → **+** → בחר "מעקב תזונה".
ל-Complication: לחיצה ארוכה על מסך השעון → Customize → בחר משבצת → "מעקב תזונה".

---

## שלב 6 — שימוש ראשון

1. פתח את האפליקציה → **התחברות עם Google**.
2. **צור משפחה** (או הזן קוד הזמנה אם מישהו כבר יצר).
3. הגדרות → **יעדים יומיים** → קלוריות וחלבון → שמור.
4. כפתור **+** → כתוב "אכלתי 2 ביצים ופרוסת לחם" → **חשב ערכים** → אשר.

**הזמנת בן משפחה:** הגדרות → הפק קוד הזמנה → שלח לו את הקוד → הוא נרשם עם Google
ומזין אותו במסך ההצטרפות. הקוד תקף 7 ימים וחד-פעמי.

---

## תקלות נפוצות

| תסמין | סיבה וטיפול |
|-------|-------------|
| ההתחברות נכשלת מיד | `GOOGLE_WEB_CLIENT_ID` שגוי, או שה-SHA-1 של ה-debug לא נרשם ב-Android client |
| "שגיאה בפענוח הארוחה" | `ANTHROPIC_API_KEY` לא הוגדר. בדוק `supabase functions logs parse-meal` |
| היומן ריק אחרי התחברות | לא הצטרפת למשפחה, או שה-RLS חוסם — ודא שהמיגרציות רצו |
| הווידג'ט מציג 0 | הטלפון עדיין לא דחף נתונים. פתח את האפליקציה בטלפון פעם אחת |
| `Unresolved reference` בבנייה | גרסת ספרייה זזה. עדכן ב-`gradle/libs.versions.toml` |

> **הערה על גרסאות ספריות:** הגרסאות ב-`gradle/libs.versions.toml` נבחרו כתואמות
> זו לזו, אך הקוד לא עבר קומפילציה בסביבה שבה נכתב (לא היה בה Android SDK).
> אם Gradle מתלונן על סמל שלא נמצא — כמעט תמיד מדובר בהתאמת גרסה ב-catalog.
