# Members backfill utility

Targets the exact named Firestore database:
`ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00`.

## Safety
- Default mode is dry-run; writes require explicit `--apply`.
- Use `owner.uid`; legacy `expectedOwnerUid` is accepted with a deprecation warning.
- Auth UID/email, workspace `memberUids`, staffId, owner/workspace, active state and exact property are cross-checked.
- Unknown, inactive, duplicate or conflicting mappings fail closed.
- No PIN data or Firestore Rules are modified. Chunks contain at most 400 writes (200 member/audit pairs).

## Setup and run
From repository root:
```powershell
cd scripts
npm install
npm test
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\\secure\\migration-service-account.json"
npm run backfill:members -- --manifest members-mapping.json
npm run backfill:members -- --manifest members-mapping.json --apply
```
Populate `projectId`, `workspaceId`, `owner.uid` and each member only after independent verification with the workspace owner. Keep credentials outside the repository. The UID must already be in `workspace.memberUids`.

Rollback only disables newly provisioned member records after correlating deterministic `MEMBERSHIP_BACKFILL` audit entries. Preserve audit logs and all PIN data.
