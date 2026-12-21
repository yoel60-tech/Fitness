# שרת MCP מרוחק לאפליקציית התזונה

שרת שמחברים ל-Claude כ-**custom connector**, כדי לרשום ולשאול על ארוחות ומדידות בשיחה.

- קוד: `functions-mcp/` (codebase נפרד בשם `mcp`; הקוד הקיים ב-`functions/` לא שונה)
- Cloud Function: `mcp`, אזור `europe-west1`, פרוטוקול Streamable HTTP (ללא session, תשובות JSON)
- אימות: OAuth 2.1 (קוד + PKCE, רישום דינמי, טוקנים מתחדשים) עם התחברות Google דרך Firebase Auth
- כתובת השרת שמחברים ל-Claude: **`https://fitness-ffe92.web.app/mcp`**

## איך זה עובד

Firebase Auth איננו שרת OAuth, ולכן השרת כולל שרת הרשאות קטן משלו. Firebase משמש להוכחת זהות בלבד (Google).

```
Claude ──► POST /mcp ──401──► /.well-known/oauth-protected-resource
Claude ──► /register, /authorize (דף: "התחברות עם Google" + אישור) , /token
Claude ──► POST /mcp  Authorization: Bearer <טוקן של השרת>
              │
              ▼  מחליף את ה-refresh token של Firebase של המשתמש ב-ID token טרי
         Firestore REST  Authorization: Bearer <ID token של המשתמש>
```

**כל קריאת נתונים רצה כמשתמש.** השרת פונה ל-Firestore בטוקן ה-Firebase של המשתמש עצמו, ולכן
`firestore/firestore.rules` מכריע מה מותר, בדיוק כמו באפליקציה (למשל: מדידות גוף קריאות רק לבעליהן).
ה-Admin SDK משמש רק לניהול טוקני ה-OAuth (`mcpCodes`, `mcpTokens`, `mcpGrants`), ואין להם כלל ב-rules,
כלומר לקוחות חסומים מהם כברירת מחדל. `parseMeal` נקרא כפונקציית callable קיימת, גם הוא עם הטוקן של המשתמש.

ה-refresh token של Firebase נשמר מוצפן (AES-256-GCM, מפתח מ-`MCP_ENC_KEY`), וטוקני השרת נשמרים כ-hash.

## הכלים

| כלי | מה עושה |
|---|---|
| `log_meal(text)` | מחפש כל מאכל ב-`savedMeals` וב-`savedItems` ומשתמש בערכים השמורים; רק מה שלא נמצא נשלח ל-`parseMeal`. אם ההתאמה לא ודאית מחזיר שאלה ולא שומר. אופציונלי: `date`, `time`, `estimate_unmatched` |
| `list_entries(date)` | ארוחות של יום (או טווח עד 31 יום, `end_date`) |
| `update_entry(entry_id, ...)` | עריכת פריטים, טקסט או זמן; הסכומים מחושבים מחדש |
| `delete_entry(entry_id, confirm=true)` | מחיקה. בלי `confirm=true` לא נמחק דבר ומוחזרת הארוחה לאישור |
| `add_measurement(...)` | משקל והיקפים. נשמר תחת יום שישי של אותו שבוע, כמו באפליקציה, ומתמזג עם מה שכבר שם |
| `list_measurements()` | מדידות, מהחדשה לישנה |
| `daily_summary(date)` | קלוריות וחלבון מול היעד שחל באותו יום (כולל `goalHistory`), פחמימות/שומן/סיבים בצירוף כיסוי |

### מתי `log_meal` שואל במקום לשמור

כל מה שהאפליקציה הייתה מנחשת בשקט, כאן הופך לשאלה (`status: "needs_clarification"`, שום דבר לא נשמר):

- שני פריטים שמורים עם אותו שם
- מילה שהוקלדה היא רק חלק משם שמור (`קוטג'` מול `קוטג' 5%` ו-`קוטג' 3%`)
- מילים שנשארו צמודות לפריט שזוהה (`ביצה קשה` מול `ביצה`)
- כמות ביחידה שהפריט השמור לא נמדד בה (`2 כוסות אורז` מול אורז שמור ב-100 גרם)
- ש-`parseMeal` עצמו ביקש הבהרה

אחרי תשובת המשתמש Claude קורא שוב עם השם המדויק, או עם `estimate_unmatched=true` אם המשתמש ביקש הערכה.

## הקמה (פעם אחת)

1. **Firebase Auth**: ודא ש-Google מופעל כספק התחברות (האפליקציה כבר משתמשת בו).
   הדומיין `fitness-ffe92.web.app` מורשה אוטומטית.
2. **מפתח**: `firebase functions:secrets:set MCP_ENC_KEY --project fitness-ffe92`
   והדבק מחרוזת אקראית ארוכה (למשל `openssl rand -base64 48`).
3. **Web API key**: ב-Firebase console, Project settings, General. שים אותו ב-`functions-mcp/.env.fitness-ffe92`
   (ראה `functions-mcp/.env.example`) או הזן כשה-CLI שואל. אם המפתח מוגבל ל-referrers, ודא שהדומיין
   `fitness-ffe92.web.app` מותר.
4. התקנה ופריסה:

```bash
cd functions-mcp && npm ci && npm test && cd ..
firebase deploy --only functions:mcp,hosting --project fitness-ffe92
```

ה-Hosting משמש רק כדי שנקודות ה-OAuth ישבו בשורש הדומיין, שם לקוחות מחפשים אותן
(`/.well-known/...`, `/authorize`, `/token`, `/register`). רק הנתיבים שב-`firebase.json` מנותבים לפונקציה.
שים לב: הפריסה מחליפה את תוכן אתר ה-Hosting הראשי של הפרויקט (`fitness-ffe92.web.app`) בדף placeholder.
אם יש לך שם אתר אחר, צור אתר נפרד (`firebase hosting:sites:create`) והגדר `MCP_PUBLIC_URL` בהתאם.

5. (מומלץ) ניקוי אוטומטי של טוקנים שפגו:

```bash
gcloud firestore fields ttls update expireAt --collection-group=mcpTokens --enable-ttl --project fitness-ffe92
gcloud firestore fields ttls update expireAt --collection-group=mcpCodes  --enable-ttl --project fitness-ffe92
```

## חיבור ל-Claude

Settings, Connectors, Add custom connector, כתובת: `https://fitness-ffe92.web.app/mcp`.
ייפתח דף התחברות: Google, ואז "אישור". יש להתחבר **עם אותו חשבון Google שבו נכנסת באפליקציה**
(אם באפליקציה עדיין לא קישרת חשבון Google, ה-uid שונה ואין נתונים; השרת יסרב עם הודעה מתאימה).

להגבלה לאנשים מסוימים: `MCP_ALLOWED_EMAILS=a@gmail.com,b@gmail.com`.

## ביטול גישה

מחיקת החיבור ב-Claude שולחת `/revoke`. לביטול מיידי מצד השרת: מחק את מסמכי `mcpGrants` של המשתמש,
או בטל את ה-sessions שלו ב-Firebase (`revokeRefreshTokens`), ואז החיבור מפסיק לעבוד.

## בדיקות

`cd functions-mcp && npm test` מריץ 40 בדיקות, בהן זרימת OAuth מלאה ושרת Firestore מדומה עם כללי גישה,
מול לקוח MCP אמיתי. הן אינן מחליפות בדיקה אחת מול הפרויקט האמיתי אחרי הפריסה.
