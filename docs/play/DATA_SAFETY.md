# תשובות לטופס Data safety

לאמת מול [הדף של Firebase על Data safety](https://firebase.google.com/docs/android/play-data-disclosure)
לפני ההגשה — ה-SDK של Firebase אוסף מזהים טכניים משלו.

## שאלות כלליות
| שאלה | תשובה |
|---|---|
| האם נאספים או משותפים נתוני משתמש | כן |
| מוצפנים בהעברה | כן |
| דרך לבקש מחיקה | כן — בתוך האפליקציה וב-`https://<project-id>.web.app/delete-account.html` |
| יצירת חשבון | OAuth (Google) |

## סוגי נתונים — הכול "Collected", שום דבר לא "Shared"
ספקי שירות (Firebase, Anthropic, YouTube API) מעבדים בשמנו ואינם "שיתוף" לפי הגדרות הטופס;
צפייה של בני משפחה היא ביוזמת המשתמש.

| קטגוריה | סוג | חובה? | מטרה |
|---|---|---|---|
| Personal info | Name, Email address, User IDs | חובה | Account management, App functionality |
| Health and fitness | Health info (יומן אכילה, משקל ומדידות) | חובה (היומן) / רשות (מדידות) | App functionality |
| Health and fitness | Fitness info (אימונים, קלוריות שנשרפו שדווחו) | רשות | App functionality |
| Photos and videos | Photos (צילום צלחת) — **Processed ephemerally** | רשות | App functionality |
| App activity | Other user-generated content (הטקסט החופשי) | חובה | App functionality |
| Device or other IDs | Device or other IDs (Firebase Auth / App Check) | חובה | App functionality, Fraud prevention & security |

**לא נאסף:** מיקום, אנשי קשר, הודעות, מידע פיננסי, היסטוריית גלישה, אבחון/קריסות.
נתוני Health Connect נשארים במכשיר ולכן אינם "Collected".
