# Members backfill utility

This utility targets the named Firestore database configured by the app:
`ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00`.

## Safety

- Default mode is dry-run; it never writes.
- Writes require an explicit `--apply`.
- A manifest must contain manually reviewed Firebase Auth UIDs and exact legacy staff document IDs.
- Duplicate UIDs/staff IDs, missing staff docs, owner/workspace mismatch, property mismatch, inactive staff, non-workspace members, or conflicting existing member docs fail closed.
- The script does not write or delete `ownerPin`, `pinCode`, or `pinCredentials`.
- Each new member uses two writes (member + audit); chunks are capped at 400 operations.
- Existing exact member mappings are skipped.

## Setup and run

From repository root:

```powershell
cd scripts
npm install
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\secure\migration-service-account.json"
npm run backfill:members -- --manifest members-mapping.json
npm run backfill:members -- --manifest members-mapping.json --apply
```

Set projectId, workspaceId, expectedOwnerUid and each member entry in members-mapping.json only after independently verifying the Google/Firebase Auth UID and the staff profile assignment with the workspace owner. Never commit a real service-account JSON file or populated production manifest.

## Rollback

The script only creates new member documents and deterministic audit records; it skips exact existing mappings and refuses conflicting ones. If a specific run must be reversed, first export and review the created member docs and correlate them with `MEMBERSHIP_BACKFILL` audit entries. Disable only the newly provisioned member docs by setting `active: false` through an approved admin operation. Do not delete PIN fields or credential documents. Preserve audit records. A rerun after correction is safe because the script revalidates existing mappings.
