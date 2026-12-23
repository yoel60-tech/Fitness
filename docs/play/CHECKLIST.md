# פרסום בגוגל פליי — מה נשאר לעשות ידנית

לפי הסדר. סימון `[ ]` = עדיין לא נעשה.

## 0. לפני הכול — אם אתם משנים שם חבילה
המשתמשים הקיימים (שנכנסו דרך כרטיס השם) מזוהים בחשבון אנונימי שקיים רק במכשיר.
שם חבילה חדש = אפליקציה חדשה = הנתונים לא יופיעו.

- [ ] להתקין קודם את הגרסה החדשה **באותו שם חבילה** (`com.fitness.app`) מעל הקיימת.
- [ ] בכל טלפון: הגדרות ← "חיבור חשבון Google".
- [ ] רק אז להחליף שם, ולהתחבר באפליקציה החדשה עם אותו חשבון Google.

## 1. שם חבילה
- [ ] לבחור שם (אי אפשר לשנות אחרי ההעלאה הראשונה). לבדוק שהוא פנוי:
  `https://play.google.com/store/apps/details?id=<השם>` צריך להחזיר "לא נמצא".
- [ ] לעדכן `applicationId` ב-`version.properties` (ואת `APP_ID` ב-`scripts/release.sh`).
- [ ] Firebase ← Project settings ← Add app ← Android עם השם החדש, ולהוריד `google-services.json` חדש
  (לתיקיות `app/` ו-`wear/`, ולסוד `GOOGLE_SERVICES_JSON` ב-GitHub).

## 2. כתובת מייל
- [ ] להחליף `CONTACT_EMAIL_TBD` ב-`TermsScreen.kt` וב-`web/delete-account.html`, ואז
  `python3 scripts/build-privacy.py`. זרימת ה-release נכשלת בכוונה כל עוד זה לא נעשה.

## 3. שרת
- [ ] Anthropic Console: להגדיר **תקרת הוצאה חודשית** והתראה. זו ההגנה האחרונה.
- [ ] (לא חובה) `functions/.env` לשינוי מכסות או מודל:
  ```
  DAILY_AI_LIMIT=40
  DAILY_PHOTO_LIMIT=10
  GLOBAL_DAILY_AI_LIMIT=500
  # CLAUDE_MODEL=claude-sonnet-5-6
  # CLAUDE_VISION_MODEL=claude-sonnet-5-6
  # ENFORCE_APP_CHECK=true
  ```
- [ ] `firebase deploy --only functions,firestore:rules,firestore:indexes,hosting`
- [ ] לבדוק ש-`https://<project-id>.web.app/privacy.html` ו-`/delete-account.html` נפתחים,
  ושמחיקה מהדף עובדת על חשבון בדיקה.
- [ ] Authentication ← Sign-in method: Google מופעל. אחרי שכל המשפחה חיברה Google — **לכבות Anonymous**.

## 4. מפתח העלאה ובנייה
- [ ] במחשב שלך: `./scripts/make-upload-key.sh`. לגבות את `upload-key.jks` והסיסמה.
- [ ] GitHub ← Settings ← Secrets: `UPLOAD_KEYSTORE_BASE64`, `UPLOAD_KEYSTORE_PASSWORD`,
  `UPLOAD_KEY_ALIAS`, `UPLOAD_KEY_PASSWORD`, `GOOGLE_SERVICES_JSON`.
- [ ] לדחוף תג `v2.6.0` (או `./gradlew :app:bundleRelease :wear:bundleRelease`) ולקבל שני קובצי AAB.
- [ ] בכל העלאה חדשה להגדיל `versionCode` ב-`version.properties`.

## 5. Play Console
- [ ] חשבון מפתח (25$) ואימות זהות. לחשבון אישי חדש Google דורשת בדיקה סגורה לפני פרסום ציבורי
  (לפי הכללים המוכרים לי: 12 בודקים, 14 יום) — לאמת את הדרישה העדכנית בקונסולה.
- [ ] להעלות את ה-AAB של הטלפון; את של השעון למסלול Wear OS
  (Setup ← Advanced settings ← Form factors ← Wear OS).
- [ ] **מיד אחרי ההעלאה:** App integrity ← להעתיק את SHA-1 ו-SHA-256 של **App signing key**
  ושל מפתח ההעלאה אל Firebase ← Project settings ← אפליקציית האנדרואיד.
  בלי זה **ההתחברות עם Google תיכשל** בהתקנה מהחנות. אחר כך להוריד `google-services.json` מחדש.
- [ ] App content: מדיניות פרטיות, Ads = לא, App access (התחברות Google חופשית), Content rating,
  Target audience (לא לסמן קבוצות מתחת לגיל 13), [Data safety](DATA_SAFETY.md),
  [Health apps + Health Connect](HEALTH_CONNECT.md), קישור מחיקת חשבון.
- [ ] [דף החנות](STORE_LISTING.md): אייקון 512×512, גרפיקה 1024×500, לפחות 2 צילומי טלפון ו-1 מהשעון.

## 6. App Check (מומלץ לפני פתיחה לציבור)
- [ ] Firebase ← App Check ← לרשום את אפליקציית האנדרואיד עם Play Integrity (אותם SHA-256).
- [ ] לבדוק בגרסה מהחנות שהכול עובד, לעקוב אחרי המדדים, ורק אז `ENFORCE_APP_CHECK=true` ופריסה.
  התקנות APK ישירות (debug) יפסיקו לעבוד, אלא אם רושמים את אסימון ה-debug שלהן.

## עלות AI (הערכה, לא נמדד)
לפי מחירון claude-opus-5 (5$ למיליון טוקנים קלט, 25$ פלט), שהוא ברירת המחדל בקוד:

| פעולה | הערכה |
|---|---|
| ארוחה בטקסט | 0.02–0.04$ |
| צילום צלחת | 0.04–0.06$ |
| משתמש פעיל (5 טקסט + תמונה ביום) | כ-5–8$ בחודש |

`claude-sonnet-5-6` (2$/10$) זול בכ-60%, ו-`claude-haiku-5-5` (0.10$/0.50$) זול בכ-98%; הדיוק בעברית ובתמונות
לא נבדק כאן, אז כדאי להשוות על כמה ארוחות לפני שמחליפים. עם התקרה הגלובלית של 500 קריאות ביום
המקרה הגרוע הוא כ-30$ ביום — להוריד את `GLOBAL_DAILY_AI_LIMIT` אם זה יותר מדי.
