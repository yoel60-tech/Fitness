# מדריך הגדרה — מהאפס עד אפליקציה עובדת

המדריך מסודר לפי סדר ביצוע. כל שלב תלוי בקודמו.

---

## מה צריך

| כלי / חשבון | למה |
|-------------|-----|
| [Android Studio](https://developer.android.com/studio) (Ladybug ואילך) | בניית האפליקציה |
| Node.js 20 | הרצת ה-Firebase CLI |
| חשבון [Firebase](https://console.firebase.google.com) | מסד הנתונים, האימות והפונקציות |
| מפתח [Claude API](https://console.anthropic.com) | מנוע פענוח הטקסט |

```bash
npm install -g firebase-tools
firebase login
```

> **חשוב לדעת מראש:** Cloud Functions חוסמות קריאות לאינטרנט חיצוני בתוכנית החינמית
> (Spark). כדי שהפונקציה תוכל לקרוא ל-Claude צריך לשדרג ל-**Blaze** (pay-as-you-go,
> דורש כרטיס אשראי). השימוש בפועל של משפחה אחת עולה גרושים, אבל בלי זה הפענוח לא יעבוד.

---

## שלב 1 — פרויקט Firebase

1. Firebase Console → **Add project**.
2. **Build → Firestore Database → Create database** → בחר אזור
   (מומלץ `eur3` או `europe-west1`) → התחל ב-Production mode.
3. **Build → Authentication → Get started → Sign-in method → Google → Enable.**
4. שדרג ל-**Blaze** (Settings → Usage and billing).

חבר את התיקייה לפרויקט:

```bash
firebase use --add     # בחר את הפרויקט, תן לו alias בשם default
```

---

## שלב 2 — האפליקציה ב-Firebase

צריך לרשום **שתי אפליקציות אנדרואיד** — אחת לטלפון ואחת לשעון. שתיהן חולקות את
אותו package name.

1. Project settings → **Add app → Android**
   - Package name: `com.fitness.app`
   - SHA-1: הרץ בתיקיית הפרויקט `./gradlew signingReport` וקח את ה-SHA1 של `debug`
2. הורד את **`google-services.json`** והעתק אותו לשני מקומות:

```
app/google-services.json
wear/google-services.json
```

> הקובץ הזה ב-`.gitignore` בכוונה — הוא ספציפי לפרויקט שלך.
> ה-SHA-1 הוא מה שמאפשר להתחברות עם Google לעבוד; בלעדיו היא תיכשל.

---

## שלב 3 — כללי האבטחה והאינדקסים

```bash
firebase deploy --only firestore:rules,firestore:indexes
```

זה מפעיל את מודל ההרשאות: בני משפחה קוראים זה את היומן של זה, אבל רק הבעלים כותב,
וקודי הזמנה לא קריאים לאף לקוח.

---

## שלב 4 — הפונקציות ומפתח Claude

```bash
cd functions
npm install
cd ..

# המפתח נשמר ב-Secret Manager, לא בקוד ולא באפליקציה
firebase functions:secrets:set ANTHROPIC_API_KEY
# הדבק את המפתח כשהוא מבקש

firebase deploy --only functions
```

הפריסה יוצרת 5 פונקציות באזור `europe-west1`:
`parseMeal`, `createFamily`, `createInvite`, `redeemInvite`, `exportXlsx`.

> אם תשנה אזור — עדכן אותו גם ב-`FirebaseProvider.FUNCTIONS_REGION` וגם ב-`REGION`
> שבקבצי הפונקציות, אחרת האפליקציה תקרא לכתובת שלא קיימת.

**הגדרות אופציונליות:**

```bash
firebase functions:config:set claude.model="claude-opus-5" claude.effort="medium"
```

---

## שלב 5 — בדיקה שהמוח עובד ⭐

זו הבדיקה הכי חשובה. הכי נוח דרך ה-Emulator:

```bash
cd functions && npm run build && cd ..
firebase emulators:start --only functions
```

ואז בטרמינל אחר:

```bash
curl -X POST 'http://127.0.0.1:5001/<PROJECT_ID>/europe-west1/parseMeal' \
  -H 'Content-Type: application/json' \
  -d '{"data":{"text":"2 ביצים וכוס חלב"}}'
```

תשובה תקינה נראית כך:

```json
{"result":{"status":"parsed","items":[{"name":"ביצה","quantity":2,...}],
 "total_calories":276,"total_protein_g":20.6,"low_confidence":false}}
```

אם זה עובד — **הלב של המערכת עובד**, וכל השאר זה אריזה.

---

## שלב 6 — בנייה והרצה

צור `local.properties` בשורש (רק נתיב ה-SDK, אין בו מפתחות):

```properties
sdk.dir=/Users/<אתה>/Library/Android/sdk
```

```bash
./gradlew :app:assembleDebug     # טלפון
./gradlew :wear:assembleDebug    # שעון
```

או פשוט לפתוח את התיקייה ב-Android Studio ולבחור configuration `app`.

**התקנה על השעון:** חבר את השעון (Wear OS → Developer options → ADB debugging),
ואז `./gradlew :wear:installDebug`.

**הוספת הווידג'ט:** בשעון — החלק שמאלה ממסך השעון → **+** → בחר "מעקב תזונה".
ל-Complication: לחיצה ארוכה על מסך השעון → Customize → בחר משבצת.

---

## שלב 7 — שימוש ראשון

1. פתח את האפליקציה → **התחברות עם Google**.
2. **צור משפחה** (או הזן קוד הזמנה).
3. הגדרות → **יעדים יומיים** → שמור.
4. כפתור **+** → "אכלתי 2 ביצים ופרוסת לחם" → **חשב ערכים** → אשר.

**הזמנת בן משפחה:** הגדרות → הפק קוד הזמנה → שלח לו → הוא נרשם ומזין את הקוד.
הקוד תקף 7 ימים וחד-פעמי.

---

## תקלות נפוצות

| תסמין | סיבה וטיפול |
|-------|-------------|
| ההתחברות נכשלת מיד | ה-SHA-1 של `debug` לא נרשם ב-Firebase, או ש-`google-services.json` ישן — הורד מחדש אחרי הוספת ה-SHA |
| `default_web_client_id` לא נמצא בבנייה | `google-services.json` חסר בתיקיית `app/` או `wear/` |
| הפענוח נכשל | הפרויקט עדיין ב-Spark. שדרג ל-Blaze — בלי זה אין יציאה לאינטרנט מהפונקציה |
| `NOT_FOUND` בקריאה לפונקציה | חוסר התאמה באזור בין האפליקציה לפריסה (שלב 4) |
| `PERMISSION_DENIED` ב-Firestore | הכללים לא נפרסו (שלב 3), או שהמשתמש עדיין לא במשפחה |
| הווידג'ט מציג 0 | הטלפון עדיין לא דחף נתונים — פתח את האפליקציה בטלפון פעם אחת |
| `Unresolved reference` בבנייה | גרסת ספרייה זזה — עדכן ב-`gradle/libs.versions.toml` |

> **הערה על גרסאות:** הגרסאות ב-`gradle/libs.versions.toml` נבחרו כתואמות זו לזו, אך
> הקוד לא עבר קומפילציה בסביבה שבה נכתב (לא היה בה Android SDK). אם Gradle מתלונן על
> סמל שלא נמצא — כמעט תמיד מדובר בהתאמת גרסה ב-catalog.
