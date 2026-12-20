# Filling in the missing macros

Carbs, fat and fibre are nullable everywhere in the app: a missing figure means
nobody measured it, and it shows as a dash rather than a zero. These scripts are
how the blanks get filled for food that was saved or logged before the feature
existed.

The work is done by Gemini, not by the app, so it costs nothing per row.

## One-time setup

1. Firebase Console -> project `fitness-ffe92` -> Project settings ->
   **Service accounts** -> **Generate new private key**.
2. Save the downloaded file as `scripts/macros/serviceAccount.json`.
3. `cd scripts/macros && npm install`

That key is a **full-admin credential that bypasses every security rule**. It is
gitignored. Never paste it anywhere. If it leaks, revoke it from the same page.

## Each run

```bash
cd scripts/macros
npm run export
```

Then, for each file in `out/`:

- paste `PROMPT.md` into Gemini, followed by the contents of one chunk file
- save the reply into `filled/` under the **same filename**
- never send Gemini the `.map.json` files

When the chunks are done:

```bash
npm run import          # dry run: prints what it would change, writes nothing
npm run apply           # actually writes
```

Run `npm run apply` a second time. It should report **0 entries updated** — the
import only fills what is still missing, so it is safe to repeat.

## Two things worth knowing

**Run it when nobody is logging.** Updating an entry rewrites its whole `items`
array, so a meal saved on a phone at the same moment could be overwritten. This
is a two-person household — just say so before starting. If it happens anyway,
running the import again fixes it.

**A skipped row is not a failure.** The importer refuses anything that fails the
`4*carbs + 4*protein + 9*fat` sanity check, has more fibre than carbohydrate, or
came back null. Those rows stay blank and can be re-exported later.
