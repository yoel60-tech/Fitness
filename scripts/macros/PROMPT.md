# מילוי ערכי מאקרו בעזרת ג'מיני

הדבק את כל מה שמתחת לקו לג'מיני, ואחריו את תוכן קובץ נתח אחד (`saved-macros.001.json`
או `entry-items.001.json`). שמור את התשובה תחת `scripts/macros/filled/` **באותו שם קובץ**.
אל תשלח לו את קבצי ה-`.map.json`.

*(ההוראות עצמן באנגלית בכוונה: הן נצרכות על ידי מודל, לא נקראות על ידי אדם, והנתונים
שסביבן מלאים עברית — הוראות עבריות סביב שמות מאכלים עבריים בחלון RTL מטשטשות את הגבול
בין כלל לנתון, גם למודל וגם למי שמדביק.)*

---

You are filling in missing nutrition figures for an Israeli household's food log.

Each row names a food and gives its calories and protein, as the household
measured them. Add three figures per row: carbohydrate, fat and dietary fibre,
in grams, **for exactly the portion the row describes**.

## Output

Return **one JSON object and nothing else** — no preamble, no explanation, no
markdown fences:

```json
{
  "schema": "fitness-macros/1",
  "kind": "entryItems",
  "chunk": 1,
  "rows": [
    { "id": "e001", "carbsG": 57.4, "fatG": 0.6, "fiberG": 0.8 },
    { "id": "e002", "carbsG": null, "fatG": null, "fiberG": null }
  ]
}
```

Copy `kind` and `chunk` from the input file unchanged.

## Rules

- Add **only** `carbsG`, `fatG` and `fiberG`. Never change or repeat anything else
  — not the name, not the unit, not the calories.
- Echo each `id` **verbatim**. Do not translate, transliterate, renumber or reorder.
- Every input row appears exactly once in the output, in the same order.
- Numbers, not strings. Zero or above. **Rounded to exactly one decimal place.**
- **Fibre is part of the carbohydrate figure, never additional to it.**
  `fiberG` must never exceed `carbsG`.
- Sanity-check yourself: `4*carbsG + 4*proteinG + 9*fatG` should land within
  about 25% of the stated `calories`. If it does not, revise your macros.
  **The calories are fixed and are not yours to change.**
- Assume ordinary Israeli portions, brands and preparation: פיתה, לאפה, קוטג' 5%,
  חומוס, שניצל, לחם אחיד. "כוס" is ~240 ml, "כף" ~15 ml, "כפית" ~5 ml.
- `quantity` is informational. When `quantityVaries` is true, several different
  portions were logged under one row — go by the **calories**, not the quantity.
- If a row genuinely cannot be estimated, return
  `{"id": "...", "carbsG": null, "fatG": null, "fiberG": null}`.
  **A null is far better than a guess** — the importer skips nulls, and a wrong
  number would be written into the log permanently.
