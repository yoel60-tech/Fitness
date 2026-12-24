import { readFile, writeFile } from "node:fs/promises";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const uidPattern = /^[A-Za-z0-9_-]{1,128}$/;

function replaceOne(text, pattern, replacement) {
  const matches = Array.from(text.matchAll(new RegExp(pattern.source, "g")));
  if (matches.length !== 1) throw new Error("Rules source differs from the reviewed layout.");
  return text.replace(pattern, replacement);
}

export function scopedRules(base, reader, owner) {
  if (!uidPattern.test(reader) || !uidPattern.test(owner) || reader === owner) {
    throw new Error("Supply distinct, valid reader and owner UIDs.");
  }
  let rules = replaceOne(base, /function signedIn\(\) \{\s*return request\.auth != null;\s*\}/,
    `function signedIn() {
      return request.auth != null && request.auth.uid != '${reader}';
    }

    function isWorkoutReaderFor(uid) {
      return request.auth != null
        && request.auth.uid == '${reader}'
        && request.auth.token.get('workoutRead', false) == true
        && uid == '${owner}';
    }

    function isWorkoutEditorFor(uid) {
      return isWorkoutReaderFor(uid)
        && request.auth.token.get('workoutWrite', false) == true;
    }

    function validWorkoutEdit(id) {
      let d = request.resource.data;
      return d.id == id && d.activityType == 'strength' && d.name is string
        && d.startedAt is int && d.date is string && d.exercises is list
        && d.exercises.size() <= 30 && d.exerciseIds is list && d.exerciseIds.size() <= 30
        && ((d.get('finishedAt', null) == null && d.get('completed', false) == false)
          || (d.get('finishedAt', null) is int && d.finishedAt >= d.startedAt && d.get('completed', false) == true));
    }

    function validPlanEdit(id) {
      let d = request.resource.data;
      return d.id == id && d.name is string && d.exercises is list && d.exercises.size() <= 30;
    }`);
  rules = replaceOne(rules, /match \/workouts\/\{workoutId\} \{\s*allow read: if isSelf\(uid\) \|\| sameFamily\(uid\);/,
    `$&
        allow read: if isWorkoutReaderFor(uid) && resource.data.get("activityType", "") == "strength";
        allow create: if isWorkoutEditorFor(uid) && validWorkoutEdit(workoutId)
          && request.resource.data.keys().hasOnly(['id','activityType','zoneId','name','startedAt','date','finishedAt','completed','exercises','exerciseIds'])
          && request.resource.data.zoneId == "Asia/Jerusalem";
        allow update: if isWorkoutEditorFor(uid) && validWorkoutEdit(workoutId)
          && resource.data.get("activityType", "") == "strength"
          && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['name','startedAt','date','finishedAt','completed','exercises','exerciseIds']);`);
  return replaceOne(rules, /match \/workoutPlans\/\{planId\} \{\s*allow read: if isSelf\(uid\) \|\| sameFamily\(uid\);/,
    `$&
        allow read: if isWorkoutReaderFor(uid);
        allow create: if isWorkoutEditorFor(uid) && validPlanEdit(planId)
          && request.resource.data.keys().hasOnly(['id','name','cycleSlot','exercises'])
          && request.resource.data.get('cycleSlot', null) == null;
        allow update: if isWorkoutEditorFor(uid) && validPlanEdit(planId)
          && request.resource.data.diff(resource.data).affectedKeys().hasOnly(['name','exercises']);`);
}

export function workoutIndexes(base) {
  const indexes = [...base.indexes];
  for (const sortField of ["startedAt", "date"]) {
    const fields = [{ fieldPath: "activityType", order: "ASCENDING" }, { fieldPath: sortField, order: "DESCENDING" }];
    if (!indexes.some(index => index.collectionGroup === "workouts" && index.queryScope === "COLLECTION" &&
      JSON.stringify(index.fields.map(f => [f.fieldPath, f.order])) === JSON.stringify(fields.map(f => [f.fieldPath, f.order])))) {
      indexes.push({ collectionGroup: "workouts", queryScope: "COLLECTION", fields });
    }
  }
  return { ...base, indexes };
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  const [rulesPath, indexPath, outputDir] = process.argv.slice(2);
  const { WORKOUT_READER_UID, WORKOUT_OWNER_UID } = process.env;
  const rules = scopedRules(await readFile(rulesPath, "utf8"), WORKOUT_READER_UID, WORKOUT_OWNER_UID);
  const indexes = workoutIndexes(JSON.parse(await readFile(indexPath, "utf8")));
  await writeFile(resolve(outputDir, "firestore.rules"), rules, { flag: "wx" });
  await writeFile(resolve(outputDir, "firestore.indexes.json"), JSON.stringify(indexes, null, 2) + "\n", { flag: "wx" });
}
