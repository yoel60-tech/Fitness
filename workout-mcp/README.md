# Fitness strength workout MCP

Private, scoped Streamable HTTP MCP at `/mcp` on a new Worker. The Fitness Android 2.5.6 repository writes performed sets to `users/{owner}/workouts` and prescriptions to `users/{owner}/workoutPlans`. The Worker queries those same collections. The client cannot select an owner or supply a query path. The Worker neither persists responses nor logs workout data.

## Tools

| Tool | Input | Output |
| --- | --- | --- |
| `strength_history` | `from` and `to` as inclusive YYYY-MM-DD dates, up to 90 days; optional `exercise` name or ID | Recorded strength sessions and sets, including open sessions with logged sets. |
| `latest_strength_workout` | Optional `finishedOnly` boolean | Latest matching session or null. Checks up to 25 newest source documents and reports insufficient coverage if that limit is reached without a match. |
| `weekly_strength_trend` | Optional `weeks` integer 1–16, default 8; optional `asOf` date | Monday-start buckets with distinct workout days, sessions, finished sessions, sets, reps, and external kg × reps for sets with a numeric load. The current week can be partial. |
| `strength_plans` | Empty object | Prescriptions labeled `planned`, with exercise targets and no performed sets. |
| `create_strength_workout`, `update_strength_workout` | Stable record ID plus a workout or explicit changes | Create or update strength only. Supply recorded set times and start/finish dates as ISO timestamps with offset. |
| `create_strength_plan`, `update_strength_plan` | Stable record ID plus a plan or explicit changes | Create or update the name and prescribed exercises. |

Session results include the stored workout date, epoch-ms start and finish, and per-set repetitions, recorded weight and recorded time. The default date is today in Asia/Jerusalem. A missing weight or timestamp is null. Sessions count only when Firestore explicitly records `activityType: "strength"` and they contain a valid recorded set. Older untyped workouts are outside the read permission and are not included. Zero sessions describes the records seen during the requested period.

Updates preserve unspecified document fields. Supplying an exercise list replaces that list, so include the complete desired list and existing exercise and set IDs when editing it. Creation has an exists-false precondition, and updates use the current document version. The Worker exposes no delete operation and does not change ownership, activity type, plan rotation assignments or other app collections.

## Provisioning and rollout

1. Review and test a **dedicated** Firebase Auth reader identity. Do not reuse a household member's existing session or use a Firestore Admin service account in the Worker. This PR deliberately leaves the active rules files alone.
2. In a reviewed rules revision, reserve a new reader UID and exclude it from the existing general signed-in rule helper, irrespective of its claims. For that one identity, add a narrowly scoped allow-read predicate requiring the dedicated UID, a `workoutRead` custom claim and the fixed owner UID, only inside the existing `workouts` and `workoutPlans` matches. The workout grant additionally requires `activityType == "strength"` and both workout queries include that equality filter. A separate `workoutWrite` claim, in addition to `workoutRead`, permits only create/update on those same collections. There is no delete grant. The rules enforce ownership through the path and use top-level field allowlists. The Worker validates the nested exercise and set schema. In particular, exclusion from normal rules must prevent the reader from creating its own profile with a family ID. See the predicate below. Run the rules tests against the proposed live rules before enabling the identity.
3. Provision the dedicated Auth identity and issue a refresh credential with the project's approved Firebase administrative flow. In a **new** Worker named `fitness-workout-reader`, set `FIREBASE_PROJECT_ID`, `WORKOUT_OWNER_UID`, `WORKOUT_READER_UID` and `FIREBASE_API_KEY`. Set `WORKOUT_READER_REFRESH_TOKEN` as a Worker secret. Generate an independent random 32-byte base64url token (43 unpadded characters) and set it as `WORKOUT_MCP_TOKEN`. Enter both secrets directly through the provider's private secret UI or interactive secret input. Deploy only this Worker.
4. Smoke-test with `tools/list` and one small read. Then attach the new `/mcp` URL to Dot through a private connector that can securely send an `Authorization` bearer header. If the Dot surface requires OAuth and cannot save a private header, use an approved connector with managed credentials or add OAuth to the separate service before attaching it. A plugin package does not deploy the backend or supply authentication. Keep credentials out of the package, URL, and prompt.
5. Tell Dot to check the latest logged session and weekly trend before suggesting a short return-to-training session. Plans are a source of exercise ideas. Only recorded sets count as performed.

Generate the review candidate with `node candidate-rules.mjs <current-rules> <current-indexes> <existing-output-directory>`, supplying `WORKOUT_READER_UID` and `WORKOUT_OWNER_UID` in the operator environment. Use a fresh output directory. The generator produces separate files, refuses to overwrite existing files, and adds the two workout indexes needed by the filtered queries. Compare the candidate with the production rules and indexes before deploying. Deploy the indexes before opening the Worker to requests.

Required rules tests before rollout: the restricted reader can get and query only the intended workout and plan collections, cannot create a profile or write under its own UID, and with `workoutWrite` can create/update only the target owner’s matching records and cannot delete, cannot read nutrition, health data or other household profiles, and cannot read another owner's workouts. Verify that existing application sessions keep their current access.

## Local checks

Run `npm install` and `npm test` with Node 22. The test connects a real MCP HTTP client to the Worker handler and uses a fake Firebase transport. For a deployment dry run use `npx wrangler deploy --dry-run`. To check candidate authorization, start the Firestore emulator bound to 127.0.0.1 with the generated rules using fake UIDs `dedicated-reader` and `athlete` and project `demo-workout-reader`. Set `WORKOUT_TEST_EMULATOR=http://127.0.0.1:<port>` and run `node --test rules.test.mjs`. Use Java locale en-US if the emulator returns a localization error for rule denials. Live access requires a dedicated identity and independent operator authentication.

## Cloudflare Workers Builds configuration

The dedicated `fitness-workout-reader` Worker uses the `codex/dot-strength-workout-reader` branch, with root directory `workout-mcp` and deploy command `npx wrangler deploy`. Keep it separate from the existing nutrition Worker. The source deployment alone must not grant Firebase access: configure runtime credentials using secret storage and verify the narrowly scoped identity before enabling any real data access. This deployment does not build or release the Android application.
