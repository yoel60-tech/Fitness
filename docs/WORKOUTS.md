# אימוני התנגדות

## כניסה ושימוש

במסך היום: אייקון המשקולת **אימוני התנגדות** בסרגל העליון, לצד מדידות ושמורים.

- אפשר ליצור תוכניות עם סדר תרגילים, יעד סטים, הצעת משקל/חזרות וזמן מנוחה.
- התחלת אימון יוצרת עותק של התוכנית ללא סטים שבוצעו. אפשר גם להתחיל אימון חופשי או לחזור על אימון קודם.
- כל לחיצה על שמור סט יוצרת רשומה בעלת מזהה עצמאי; לחיצה כפולה מהירה מסוננת.
- המשקל אופציונלי: ריק נשמר כ־null ואינו הופך לאפס. חזרות חייבות להיות מספר שלם חיובי.
- שינויים באימון אינם משנים את התוכנית. אפשר לשמור כתוכנית חדשה או לעדכן במפורש את המקור.
- מחיקת תוכנית אינה מוחקת אימונים. אימון שהושלם עדיין ניתן לתיקון.
- אין מגבלה של אימון אחד ליום. הממשק מכוון לאימון פעיל אחד בכל פעם.

## הזנת סטים וגרפים

הוספת סט מציגה משקל וחזרות בלבד. פעולות תרגיל נוספות נמצאות בתפריט שלוש הנקודות.
עריכה באמצעות אייקון העיפרון פותחת שדות בתוך הסט הנבחר; טיוטת הסט החדש נשמרת בנפרד.
אפשר לשמור או לבטל את העריכה באותה רשומה. הביצוע הקודם וסיכום הנפח נפתחים לפי צורך.
גרפי האימונים מתאימים את הטווח האנכי לערכים המוצגים, עם שוליים ויחידות קריאות.
בחזרות סימוני הציר נשארים מספרים שלמים; משקל ונפח תומכים גם בטווחים קטנים ועשרוניים.

## טיימר ונתונים לא מקוונים

זמן המנוחה נשמר לכל תרגיל (ברירות מחדל ניתנות לשינוי: מורכב 120 שניות, מבודד 60, משקל גוף 90).
שמירת סט חדש באימון פעיל מתחילה ספירה לאחור. יש הוספת 30 שניות, דילוג והתחלה מחדש.
זמן היעד נשמר באימון, כך שסגירת מסך, נעילה או הפעלה מחדש אינם מאפסים את הספירה.
יש משוב רטט כשהספירה מסתיימת במסך פתוח; **לא מתוזמנת התראת מערכת כשהיישום סגור או ברקע**.

הכתיבות נכנסות לתור המקומי המתמיד של Firestore. הממשק אינו ממתין לאישור השרת כדי לאפשר רישום נוסף.
אירועי metadata מעדכנים את חיווי הסנכרון. כישלון מדווח למשתמש, ובאימון יש פעולת שמירה חוזרת.
רק מידע שכבר נטען זמין אופליין; אין להסיק מהיעדר ביצוע קודם במטמון שאין היסטוריה בענן.
טקסט שטרם אושר כסט אינו רשומת ביצוע. עריכת אותו אימון ממכשירים שונים בו־זמנית אינה נתמכת:
Firestore משתמש בכתיבה האחרונה למסמך.

## אחסון

### כלל העלאת משקל, שמות וניתוח

- חיווי העלאת משקל נבדק מול שלושת האימונים האחרונים שהושלמו ושבהם בוצע התרגיל (לא שלוש הצלחות נבחרות).
  ברירת המחדל: לפחות 15 חזרות בכל הסטים, באותו משקל חיצוני בשלושתם. ניתן לבחור לכל תרגיל
  "לפחות סט אחד" דרך "כלל 15" או תפריט התרגיל. סטים עם משקל ריק אינם מפעילים חיווי.
  סטי חימום נכללים בכלל "כל הסטים" משום שאין עדיין סיווג נפרד לחימום.
  החיווי מציג תאריכים וחזרות, והוא מוסתר לאחר תיעוד משקל גבוה יותר. אין שינוי משקל אוטומטי.
- שינוי שם מעדכן רק את `name` בספריית התרגילים. בכל התצוגות השם הנוכחי נפתר לפי `exerciseId`;
  שמות הצילום ההיסטורי נשארים כגיבוי. אין העברה/מחיקה של סטים, אין שינוי מזהים ואין מיזוג תרגילים.
- "התקדמות וניתוח" נגיש מעמוד האימונים הראשי. משתמש בנתוני מדידות הגוף הקיימים ללא העתקה.
  ניתן לבחור עד 6 סדרות, טווח 12/26/52/104 שבועות, ומשקל מרבי, חזרות במשקל קבוע, נפח או מספר סטים.
- סדרות הניתוח מקובצות לשבועות שני–ראשון, לפי תאריך הביצוע. מדד האימון מחושב לכל אימון ואז ממוצע לשבוע;
  מדידות הגוף ממוצעות באותו שבוע. אין השלמת שבועות חסרים, ואימונים פתוחים אינם משתתפים.
  השבוע הנוכחי חלקי. הקריאה מוגבלת ל־2,000 אימונים ומציגה חיווי כשצריך לצמצם טווח.
- בהשוואה משולבת מוצג אחוז שינוי מהשבוע הראשון הזמין של כל סדרה בטווח, עם ערך ותאריך בסיס לכל אחת.
  בסיס אפס לא מנורמל. בערכים מקוריים מוצגים גרפים נפרדים כדי לא לערבב יחידות או צירים.
- פירוט סטטיסטי כולל n שבועות, מספר תצפיות מקור, ממוצע, סטיית תקן מדגמית ושיפוע OLS לפי זמן אמיתי בשבועות.
  הקשר בין שתי סדרות כולל תרשים פיזור, Pearson ו־Spearman עם דירוג ממוצע בקשרים,
  ומתאם של הפרשים בין שבועות רצופים בלבד. n מפורש, פחות מ־3 זוגות או שונות אפס מחזירים מקף.
  אין רווחי סמך או מבחני מובהקות המתעלמים מתלות בזמן; מוצגת ההבחנה בין קשר תיאורי לסיבתיות.
  לחיצה בגרף המגמה פותחת פירוט שבוע עם גישה לסטים ומדידות המקור.

שדות התרגיל החדשים אופציונליים לאחור; אין שינוי בכללי Firestore או באינדקסים לצורך הגרסה הזאת.

- `users/{uid}/strengthExercises/{id}` — ספריית תרגילים אישית, סוג, מנוחה ומשקל אחרון, לרבות null.
- `users/{uid}/workoutPlans/{id}` — תוכניות עם מרשמי תרגילים, ללא סטים שבוצעו.
- `users/{uid}/workouts/{id}` — אימון מלא: תאריך, אזור זמן, זמנים, מקור התוכנית, יעד הטיימר,
  מערך מופעי תרגילים ובכל מופע מערך סטים עם מזהה, משקל, חזרות וזמן ביצוע.

הנתונים נשמרים כשדות Firestore טבעיים, לא כמחרוזת JSON. שדות העזר `exerciseIds` ו־`completed`
מאפשרים שאילתות להיסטוריית תרגיל ולביצוע האחרון בלי לסרוק את כל האימונים.
`exerciseIds` כולל תרגילים שבוצע בהם לפחות סט אחד, כך שתרגיל שדולג לא מסתיר את הביצוע הקודם.
היסטוריה וגרפים נטענים ב־30 רשומות בכל פעם עם אפשרות לטעון עוד.

נפח מחושב מהמקור: משקל × חזרות וסכום הסטים עם משקל מתועד. נפח של אימון משקל גוף בלבד הוא null.
גרף חזרות מסנן לפי משקל מדויק (כולל ללא משקל), וגרפי משקל ונפח מציגים רק נתונים מתאימים.
לחיצה על נקודה פותחת את האימון. חיזוקים משווים חזרות באותו משקל או משקל באותו מספר חזרות,
לעומת האימון הקודם; הם אינם מציגים הערכת 1RM או הכרזה על שיא כל הזמנים.

כללי הגישה מאפשרים קריאה לבעלים ולמשפחה וכתיבה רק לבעלים. הממשק הנוכחי מציג את החשבון המחובר.

## פריסה ובדיקות

יש לפרוס את השינויים ב־`firestore/firestore.rules` וב־`firestore/firestore.indexes.json`
לפני שימוש בגרסה זו מול Firebase אמיתי. ללא הפריסה הכתיבות החדשות יידחו ושאילתות ההיסטוריה עשויות להיכשל.
אין צורך ב־Cloud Function או בתלות Android חדשה. אין מיגרציה לנתונים קיימים.
בדיקות מקומיות אינן פורסות דבר לסביבת הייצור.

```powershell
./gradlew.bat :app:assembleDebug :core:testDebugUnitTest :app:lintDebug
```

בדיקת כללי הגישה משתמשת רק בפרויקט דמה ובפורט מקומי ייעודי:

```powershell
java -jar <path-to-firestore-emulator.jar> --host 127.0.0.1 --port 8187 --project_id demo-workout-tests --rules firestore/firestore.rules
# בחלון נוסף:
node --test firestore/workouts.rules.test.mjs
```

יש להשלים בדיקה במכשיר/אמולטור Android:

1. צור תוכנית עם תרגיל משקולות ותרגיל משקל גוף. התחל אימון ושנה את הסדר רק בו.
2. רשום 60×10, אחריו 62.5×8, ובתרגיל משקל הגוף 12 חזרות במשקל ריק.
3. הפעל מצב טיסה, הוסף סט, סגור ופתח את האפליקציה והמשך באימון הפעיל.
4. ודא שהטיימר נשמר, אפשר להוסיף/לדלג/להתחיל מחדש, ושנעילת מסך אינה מאפסת אותו.
5. חזור לרשת ובדוק שחיווי ההמתנה נעלם ושהנתונים נשמרו בענן.
6. סיים, ערוך ומחק סט, שנה תאריך, וחזור על האימון: אין סטים מסומנים מראש כבוצעו.
7. בצע אימון נוסף ובדוק ביצוע קודם, גרפים וחיזוק רק בהשוואה תקפה.
8. בדוק מקלדת עברית, פסיק עשרוני, מסך קטן, טקסט מוגדל ושני אימונים באותו יום.


## End-of-workout recap (2.5.4)

Finishing or opening a completed workout shows a recap first and scrolls to the top. Set editing is available through an explicit details/edit button. Each performed exercise is grouped by stable catalog ID, including repeated entries and renamed exercises. The previous completed performance before the selected workout is the comparison baseline; up to three prior performances provide descriptive mean set/repetition totals. Derived summaries are recomputed after edits and are not stored.

Performance compares load/repetition envelopes independently of set count: every previous combination must be matched or exceeded, and at least one combination must improve, to label improvement. The reverse is labelled lower; incomparable combinations are mixed, not a claimed regression. Missing load is a separate category, never inferred body mass or zero. Set count, total repetitions and external volume are separate workload metrics. No statistical significance or long-term trend is inferred from this summary.

Queries reuse the completed exercise-history index with limit 3; current/future/open workouts are excluded. Loading, failed history, cached results and first recorded performance have distinct UI states. Retry reloads history. Tests cover volume-only increases, load/repetition tradeoffs, bodyweight, multiple performance combinations, chronological filtering, duplicates and renamed/repeated exercise entries.


## Personal activities and rotation (2.5.5)

Workouts, exercise catalogs and plans remain scoped to the signed-in UID. Signing out clears the navigation graph and its ViewModels. Each spouse selects their own A/B plans; designation updates the selected slot and clears its previous holder in an atomic Firestore batch. Queries load the most recent completed workout for each assigned plan independently of the paginated history (planId/completed/startedAt index). A starts the cycle when there is no completed assigned-plan workout; open workouts and unrelated activities do not advance it. Renaming plans preserves their IDs; updating a plan from a workout preserves its cycle slot.

YouTube and walking are completed activity records in the same history with optional distance, editable performed minutes, video URL and source video duration. Older workout documents deserialize as strength workouts; no migration or deletion occurs. Paste a supported YouTube video link to fill title and duration through the authenticated europe-west1 youtubeWorkoutMetadata callable, using the official YouTube Data API. A YouTube-only server API key is stored in Secret Manager; no key enters the APK. Public metadata caches for 24 hours; unavailable/private/live videos may need manual duration. The app never infers exercises performed, actual attendance or calories from a video. Metadata lookup requires connectivity; manual recording queues normally offline.

Each set row, inline editor and next-set composer shows the corresponding ordinal from the previous completed performance. Numeric arrows retain existing callbacks, including nutrition quantity rescaling and re-anchoring after manual macro correction. Steps: weight 0.5 kg, repetitions 1, food mass/volume 10 g/ml, kilograms/liters 0.1, cups/spoons/portions 0.25, discrete units 1, meal calories 10, macros 1 g, calorie goals 50, protein goals 5 g, body measurements 0.5. Decimal arithmetic avoids floating-point drift; decrement respects minimum bounds and never infers a blank bodyweight field.

Verification: core regression tests plus rotation/serialization/URL/unit-step cases; TypeScript metadata tests; emulator ownership tests and callable integration with stubbed YouTube response; live official API metadata lookup; Android build and lint. Physical-device UI verification remains required.


## Chart comparison scaling (2.5.6)

The default joint trend view now uses baseline-centered standardized change: (weekly value - first observed weekly value) / sample SD of the observed weekly means in the selected range. Unlike percent change, it is invariant to an additive baseline shift and positive unit conversions. It compares movement relative to each series' observed temporal variability, not physiological improvement, measurement error or statistical significance. Range changes recompute both the baseline and SD; different first-observation dates are shown in the legend. Require at least three observed weeks and positive finite SD. Constant series and insufficient data show explicit reasons rather than fabricated scales; missing weeks stay missing. Percent change and separate raw-unit charts remain selectable. Source-unit SD, final normalized change, and raw weekly values on tap are shown, and descriptive statistics/correlations continue to use original values.
