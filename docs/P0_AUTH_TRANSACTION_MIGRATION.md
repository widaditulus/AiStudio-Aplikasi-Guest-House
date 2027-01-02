# P0 — Authentication, Rules, and Anti-Double-Booking Migration

## Repository anchor

- Repository: `widaditulus/AiStudio-Aplikasi-Guest-House`
- Baseline branch: `main`
- Baseline commit: `843f60c6f2fa2aec359b1e8236b19e3e2ecc19d1`
- The root contains `firestore.rules`, `firestore.test.js`, and `firebase.json`.
- No `functions/` directory or `storage.rules` existed at the baseline.
- Firestore is configured with a named database ID in `firebase.json`, and `FirestoreProvider.kt` opens that named database.

## Confirmed source findings

1. `firestore.rules`: workspace validation and writes require `ownerPin`; staff validation requires `pinCode`. Workspace and staff document reads are member-readable.
2. `LivingOpsViewModel.kt`: `loginAsOwner` and `loginAsStaff` compare PIN values on-device.
3. `WorkspaceAndRoleGateScreens.kt`: UI pre-populates owner PIN `1234` and advertises initial staff PINs `1111`, `2222`, `3333`.
4. `LivingOpsRepository.kt`: workspace creation falls back to `1234`; initial staff provisioning writes fixed PINs; `recordRoomTransaction` creates a batch with transaction, room, reservation and audit writes, without an atomic read/lock of current room/reservation state.
5. `RoomBoardScreen.kt`: reservation conflict check is performed against already-loaded ViewModel state; it cannot be the authoritative concurrency guard.
6. `NetworkSyncMonitor.kt`: uploads KTP under a workspace path and requests a Firebase download-token URL. The current UI uses the KTP sync status but does not consume the local `remoteDownloadUrl` field.
7. Android manifest already points to `backup_rules.xml` and `data_extraction_rules.xml`; the baseline files are templates with no KTP exclusions.

## Important named-database constraint

Cloud Storage Security Rules cross-service `firestore.get/exists` can only access the default Firestore database when multiple databases are active. This app uses a named Firestore database, so Storage rules must not pretend to enforce workspace membership by querying that database. See the Firebase Storage Rules documentation: https://firebase.google.com/docs/storage/security/rules-conditions

## Storage policy introduced in this tranche

- New object layout: `ktp_photos/{uploaderUid}/{workspaceId}/{propertyId}/{photoId}.jpg`.
- Room queue schema is migrated from v1 to v2 with `ownerUid`; queue reads, pending counts, upload selection, and status updates are scoped to that UID.
- Legacy queue rows receive an empty UID during migration and are quarantined (not automatically uploaded under whichever account signs in). They require a separately verified recovery or deletion process.
- Only the authenticated uploader UID may read or write within their own namespace.
- Uploads must be JPEG and no larger than 148 KiB.
- Client-side delete is denied.
- Other Storage paths are denied by default.
- The client no longer requests a long-lived download-token URL; it records the Storage object path only.
- The Room migration clears locally cached legacy download-token URLs. This does not revoke any previously issued token URL that may already have been copied or shared; those objects/tokens require a separate inventory and revocation/rewrite process.
- This is intentionally an uploader-isolated interim policy. It does not grant owner cross-user access or assert staff branch authorization. A trusted backend must mediate owner/manager access in a later migration.
- Existing legacy objects under `ktp_photos/{workspaceId}/{propertyId}/...` are not covered by the new rule. Do not deploy Storage rules until legacy objects and queued uploads have been inventoried and a migration/retention plan is approved.

## PIN credential migration contract (backend not present yet)

### Data model

Move PIN verifier material out of member-readable workspace/staff documents:

- `workspaces/{workspaceId}/private_credentials/owner`
  - `algorithm: "scrypt"`
  - `salt: base64`
  - `hash: base64`
  - `hashVersion: 1`
  - `updatedAt: server timestamp`
- `workspaces/{workspaceId}/private_credentials/staff_{staffId}`
  - same fields, plus `staffId`
- `workspaces/{workspaceId}/members/{uid}`
  - `role: "OWNER" | "STAFF"`
  - `assignedPropertyId` (staff only)
  - `staffId` (staff only)
  - `active`
  - `updatedAt`

Private credential documents must have no direct client read/write rule. The server Admin SDK is the only writer/reader. Never put the PIN or its hash into a member-readable workspace/staff document or a callable response.

### Callable contracts

1. `migrateWorkspaceCredentials`
   - Authenticated owner UID only.
   - Reads legacy PIN fields server-side, creates a random salt and scrypt verifier, writes private credential documents, and removes plaintext fields only after the verifier is persisted.
   - Idempotent; emits an audit event without PIN, salt, or hash.
   - Must explicitly target the named Firestore database used by Android.
2. `verifyRolePin`
   - Input: `workspaceId`, `principalType`, `principalId` for staff, and `pin`.
   - Applies rate limits keyed by UID + workspace + principal; use transactionally updated counters and bounded lockout windows.
   - Compare derived hashes with constant-time comparison.
   - Returns only verified role/session metadata, never credential material.
   - Reject inactive staff and staff assigned to a different property.
3. `voidTransaction`
   - Input: `workspaceId`, `transactionId`, `reason`, `idempotencyKey`.
   - Rechecks owner authority on the server, rejects already-voided transactions, and writes audit metadata atomically.
   - Financial reversal/ledger entries must be designed in P1-Data; do not silently rewrite PB1, MDR QRIS, deposit, or cash formulas.
4. `recordRoomTransaction`
   - Input: `workspaceId`, `roomId`, optional `reservationId`, `idempotencyKey`, guest/transaction intent and the existing pricing inputs.
   - Server transaction reads idempotency record, room, workspace/property config, and linked reservation before any write.
   - Reject stale room state, occupied-room check-in, mismatched property/room reservation, non-scheduled reservation, expired/cancelled reservation, and overlapping active reservations.
   - On success atomically creates the transaction and audit event, updates room occupancy, updates linked reservation, and records the idempotency result.
   - Preserve current PB1/MDR/deposit/discount arithmetic exactly; port existing formulas with golden test vectors before changing client call sites.
5. `createReservation`
   - Must also be server-authoritative and idempotent; checking conflicts only at check-in is too late to prevent two concurrent reservations for the same room/time window.

### Firestore rules rollout

Do not tighten current workspace/room/transaction write rules until every corresponding Android write path calls the trusted backend. Then:
- Reject `ownerPin` and `pinCode` fields on workspace/staff documents.
- Deny all direct client access to `private_credentials`.
- Use server-owned member authorization records for role and `assignedPropertyId`.
- Restrict room/transaction/reservation writes to server callables; client direct writes to these sensitive fields must fail.
- Keep workspace reads only after plaintext PIN fields have been removed from all documents.

## Migration and rollback

- The Room v1→v2 schema change is forward-only for older installed binaries: a previously released v1 APK does not know the new column and cannot be assumed to open a v2 database. Do not downgrade to a v1 APK after installing this build. Roll back application behavior only with a hotfix that still understands Room schema v2, or first complete an explicitly tested data export/rollback procedure.
- The Room migration preserves legacy rows but assigns `ownerUid = ''`; those rows are quarantined and are not synced or displayed to a signed-in account until ownership is independently verified.

1. Deploy callable functions and tests first, targeting the named Firestore database explicitly.
2. Release Android compatibility code that calls the new callables while legacy credential fields still exist.
3. Run idempotent credential migration for each workspace; verify counts and owner/staff login before deleting legacy fields.
4. Remove PIN fields from client models, Firestore payloads, and UI defaults; then deploy rules that reject the legacy fields.
5. Migrate Storage object paths and UID-scope the Room KTP queue before deploying the new Storage rules to production.
6. Rollback by reverting the Android client to the previous compatible version only while legacy fields are still retained. After plaintext deletion, keep callable verification available; never restore plaintext PINs as a rollback mechanism.
7. Do not deploy rules or functions from this draft without project-specific review and emulator tests.

## Runtime verification matrix

- PIN: correct/incorrect owner PIN; correct/incorrect staff PIN; inactive staff; wrong branch; outsider; rate-limit threshold; lockout expiry; concurrent PIN attempts.
- Migration: owner-only; idempotent repeat; partially migrated workspace; missing legacy field; no PIN/hash in logs or callable responses.
- Room: two simultaneous check-ins for one room; duplicate idempotency key; different keys racing on the same room; extension with stale due time; invalid reservation state.
- Reservation: overlapping reservations from two clients; adjacent non-overlapping windows; cancelled/no-show reservations; same reservation submitted twice.
- Void: staff denied; owner allowed; repeated void denied/idempotent; reason required; audit record immutable.
- Storage: uploader can upload/read own file; other user denied; unauthenticated denied; invalid property/path denied; oversize/non-JPEG denied; client delete denied.
- Backup: inspect Android backup/transfer artifacts and verify KTP image directory and KTP queue DB are absent.

## Verification status

This commit contains source changes and test definitions only. No Firebase Emulator Suite, Android Gradle build, emulator, production Firebase project, or migration has been run from this environment. Do not claim runtime reproduction or deploy readiness.
