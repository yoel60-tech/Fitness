#!/usr/bin/env python3
"""Generates web/privacy.html from the text shown in the app (TermsScreen.kt).

    python3 scripts/build-privacy.py          # rewrite the page
    python3 scripts/build-privacy.py --check  # fail when the page is stale
"""
import html
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCE = ROOT / "app/src/main/java/com/fitness/app/feature/terms/TermsScreen.kt"
TARGET = ROOT / "web/privacy.html"
TAGS = {"PART": "h2", "HEAD": "h3", "PARA": "p", "BULLET": "li"}


def constant(text, name):
    return re.search(rf'const val {name} = "([^"]*)"', text).group(1)


def build():
    text = SOURCE.read_text(encoding="utf-8")
    values = {name: constant(text, name) for name in ("UPDATED", "CONTACT_EMAIL")}
    body, in_list = [], False
    for kind, raw in re.findall(r'Block\(Kind\.(\w+), "((?:[^"\\]|\\.)*)"\)', text):
        value = raw.replace('\\"', '"')
        for name, replacement in values.items():
            value = value.replace("$" + name, replacement)
        if (kind == "BULLET") != in_list:
            body.append("<ul>" if kind == "BULLET" else "</ul>")
            in_list = kind == "BULLET"
        body.append(f"<{TAGS[kind]}>{html.escape(value)}</{TAGS[kind]}>")
    if in_list:
        body.append("</ul>")
    return f"""<!doctype html>
<html lang="he" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>מדיניות פרטיות ותנאי שימוש — מעקב תזונה</title>
<link rel="stylesheet" href="style.css">
</head>
<body>
<h1>מעקב תזונה (Fitness)</h1>
<p>{html.escape(values["UPDATED"])} · <a href="delete-account.html">מחיקת חשבון</a></p>
{chr(10).join(body)}
</body>
</html>
"""


if __name__ == "__main__":
    page = build()
    if "--check" in sys.argv:
        if not TARGET.exists() or TARGET.read_text(encoding="utf-8") != page:
            sys.exit("web/privacy.html is stale: run python3 scripts/build-privacy.py")
    else:
        TARGET.write_text(page, encoding="utf-8")
