# Members backfill — dry-run report

**Status: NOT EXECUTED — no Firestore reads or writes were performed.**

This report records the repository-side preparation only. It is not a report of the target Firebase project's data.

## Anchor

- Repository branch: `security/p0-auth-rules-antidoublebooking`
- Named database: `ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00`
- Workspace ID: not supplied
- Project ID: not supplied
- Expected Owner UID: not supplied
- Verified Firebase Auth staff UID / email / staffId manifest: not supplied
- Service-account credential: not supplied (and must not be committed)

## Dry-run result

| Metric | Result |
|---|---:|
| Workspace documents inspected | N/A |
| Firebase Auth accounts checked | N/A |
| Manifest mappings supplied | 0 (empty template) |
| Staff documents inspected | N/A |
| Existing member documents inspected | N/A |
| Exact existing mappings | N/A |
| Mismatches detected | N/A |
| Member documents planned | N/A |
| Audit documents planned | N/A |
| Firestore writes performed | **0** |

No mismatch count can be reported until a populated, manually reviewed manifest is run against the target project. The empty template is intentionally not a production manifest.

## Rollback safety

- Current preparation has no remote side effects.
- No `members/{uid}` documents were created.
- No audit documents were written.
- No `ownerPin`, `pinCode`, or `pinCredentials` document was changed or deleted.
- No Firestore Rules were changed.
- No Android Callable feature flag was enabled.

After a real apply, each new member and its audit record are committed in the same Firestore transaction, at no more than 400 writes per chunk. Rollback must disable only newly provisioned member records after reviewing the deterministic `MEMBERSHIP_BACKFILL` audit records; preserve audit history and all PIN material.

## Required next action

Populate `scripts/members-mapping.json` using independently verified Firebase Auth UIDs, Auth emails, staff profile IDs, and property assignments. Run the dry-run first with a dedicated least-privilege migration service account. Review the complete report and only then explicitly pass `--apply`.
