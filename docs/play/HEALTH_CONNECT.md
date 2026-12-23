# Health apps declaration ו-Health Connect

## Health apps declaration (App content)
מאפיינים לסמן: **Activity and fitness**, **Nutrition and weight management**.
לא מכשיר רפואי, לא מחקר על בני אדם.

## הרשאות Health Connect (קריאה בלבד) — הנימוק לכל אחת
הטופס באנגלית; אפשר להדביק כמו שהוא.

| הרשאה | Justification |
|---|---|
| READ_STEPS | Shows today's step count next to the calorie balance on the home screen. |
| READ_ACTIVE_CALORIES_BURNED | Shows calories burned today next to calories eaten, so the user sees their daily balance. |
| READ_TOTAL_CALORIES_BURNED | Preferred source for the same daily balance, as it already includes resting energy. |
| READ_BASAL_METABOLIC_RATE | Adds resting energy to active calories when total calories are not available. |

**Data handling:** Read on demand, displayed on screen only. Never written back, never sent to a server,
never shared, never used for ads.

## מה כבר קיים בקוד
- מסך ההסבר (rationale) ש-Health Connect פותח הוא מדיניות הפרטיות.
- המדיניות כוללת סעיף "נתונים מ-Health Connect".
- אין הרשאות כתיבה ואין קריאה ברקע.
