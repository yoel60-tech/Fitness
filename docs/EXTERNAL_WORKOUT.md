# קליטת אימון מאפליקציה אחרת ("אימון קצר")

אפליקציית התזונה קולטת קישור:

```
fitness://workout?id=sw-1766500000000&minutes=12&kcal=95&at=1766500000000&name=%D7%91%D7%98%D7%9F
```

| פרמטר | חובה | ערכים |
|---|---|---|
| `minutes` | כן | מספר שלם 1–600 |
| `kcal` | לא | 1–5000. בלעדיו: הערכה לפי משקל (6 MET), ומסומן "הערכה" |
| `id` | מומלץ | אותיות/ספרות/`-`/`_`, עד 64. אותו `id` נשמר פעם אחת |
| `at` | לא | סיום האימון, epoch millis, עד 30 יום אחורה. ברירת מחדל: עכשיו |
| `name` | לא | עד 60 תווים, URL-encoded |

המשתמש תמיד מאשר לפני שמירה. שום דבר לא נשלח בחזרה.

## מה "אימון קצר" (RikiGrossman/Sport-) צריך להוסיף
הריפו ההוא לא שונה. היום הוא לא מחשב קלוריות, לכן מספיק לשלוח דקות. ב-`index.html`,
בתוך `finish(completed)`, כפתור במסך הסיום (לא מעבר אוטומטי):

```js
var endedAt = Date.now();
btn.onclick = function(){
  window.location.href = 'fitness://workout?id=sw-' + endedAt + '&at=' + endedAt +
    '&minutes=' + mins + '&name=' + encodeURIComponent('אימון קצר');
};
```

Capacitor אמור להעביר כתובת עם סכימה זרה ל-Android כ-`ACTION_VIEW`. זה **לא נבדק** על מכשיר;
אם לא קורה כלום, צריך פלאגין קטן שמפעיל את ה-Intent (או `@capacitor/app-launcher`).
