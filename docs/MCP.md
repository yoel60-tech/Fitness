# שרת MCP מרוחק לאפליקציית התזונה

שרת שמחברים ל-Claude כ-**custom connector**, כדי לרשום ולשאול על ארוחות ומדידות בשיחה.

- קוד: `functions-mcp/` (שרת Node, פרוס ב-Render בתוכנית החינמית; הקוד הקיים בריפו לא שונה)
- פרוטוקול: Streamable HTTP (ללא session, תשובות JSON)
- אימות: OAuth 2.1 (קוד + PKCE, רישום דינמי, טוקנים מתחדשים) עם התחברות Google דרך Firebase Auth

## איך זה עובד

Firebase Auth איננו שרת OAuth, ולכן השרת כולל שרת הרשאות קטן משלו. Firebase משמש להוכחת זהות בלבד (Google).

**כל קריאת נתונים רצה כמשתמש.** השרת פונה ל-Firestore (REST) בטוקן ה-Firebase של המשתמש עצמו, ולכן
`firestore/firestore.rules` מכריע מה מותר, בדיוק כמו באפליקציה (למשל: מדידות גוף קריאות רק לבעליהן).
אין ל-Render שום הרשאת Admin לפרויקט. `parseMeal` נקרא כפונקציית callable הקיימת, גם הוא עם הטוקן של המשתמש.

**אין מסד נתונים.** כל קוד וטוקן הוא מטען מוצפן (AES-256-GCM, מפתח `MCP_ENC_KEY`) שמכיל בתוכו את
ה-refresh token של Firebase. לכן ריסטארט או שינה של התוכנית החינמית לא מנתקים את החיבור.
המחיר: אי אפשר לבטל טוקן בודד בצד השרת. ביטול אמין: ביטול ה-sessions של המשתמש ב-Firebase
(החיבור נופל בחידוש הבא), או החלפת `MCP_ENC_KEY` (מנתקת את כולם).

## הכלים

| כלי | מה עושה |
|---|---|
| `log_meal(text)` | מחפש כל מאכל ב-`savedMeals` וב-`savedItems` ומשתמש בערכים השמורים; רק מה שלא נמצא נשלח ל-`parseMeal`. אם ההתאמה לא ודאית מחזיר שאלה ולא שומר. אופציונלי: `date`, `time`, `estimate_unmatched` |
| `list_entries(date)` | ארוחות של יום (או טווח עד 31 יום, `end_date`) |
| `update_entry(entry_id, ...)` | עריכת פריטים, טקסט או זמן; הסכומים מחושבים מחדש |
| `delete_entry(entry_id, confirm=true)` | מחיקה. בלי `confirm=true` לא נמחק דבר |
| `add_measurement(...)` | משקל והיקפים, תחת יום שישי של אותו שבוע כמו באפליקציה, ומתמזג |
| `list_measurements()` | מדידות, מהחדשה לישנה |
| `daily_summary(date)` | קלוריות וחלבון מול היעד שחל באותו יום |

`log_meal` שואל במקום לשמור כשיש: שני פריטים שמורים באותו שם; שם שהוקלד שהוא רק חלק משם שמור
(`קוטג'` מול `קוטג' 5%`); מילים צמודות לפריט שזוהה; כמות ביחידה שהפריט לא נמדד בה;
או ש-`parseMeal` עצמו ביקש הבהרה.

## הגדרה

משתני סביבה ב-Render (`functions-mcp/render.yaml`):

| משתנה | |
|---|---|
| `MCP_ENC_KEY` | מחרוזת אקראית ארוכה (חובה) |
| `MCP_WEB_API_KEY` | ה-Web API key של Firebase (Project settings, General). ציבורי. חייב להיות לא מוגבל לאפליקציית אנדרואיד |
| `FIREBASE_PROJECT_ID` | `fitness-ffe92` |
| `MCP_ALLOWED_EMAILS` | אופציונלי: רשימה מופרדת בפסיקים |

**חובה, פעם אחת:** ב-Firebase console, Authentication, Settings, Authorized domains, להוסיף את
הדומיין של השירות ב-Render (`<שם>.onrender.com`). בלי זה התחברות Google בדף האישור נכשלת.

חיבור ל-Claude: Settings, Connectors, Add custom connector, כתובת `https://<שם>.onrender.com/mcp`.
יש להתחבר עם אותו חשבון Google שבו נכנסים באפליקציה. התוכנית החינמית נרדמת אחרי כמה דקות ללא תנועה,
ולכן הבקשה הראשונה אחרי הפסקה לוקחת כחצי דקה.

## בדיקות

`cd functions-mcp && npm test`: 40 בדיקות, כולל זרימת OAuth מלאה מול לקוח MCP אמיתי ושרת Firestore מדומה עם כללי גישה.
