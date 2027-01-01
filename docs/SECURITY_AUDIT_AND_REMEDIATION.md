# Security, Transaction Integrity & Offline Sync Audit

Repository: `widaditulus/AiStudio-Aplikasi-Guest-House`  
Audit branch: `audit/security-integrity-hardening`  
Baseline: `main` as inspected on 2027-01-01  
Scope: static source review. No production Firebase project, APK, emulator, or live Storage rules were accessed.

## Executive summary

The application has a useful offline-first foundation, but the current trust boundary is unsafe: staff/owner roles are represented by PIN checks inside the Android client while Firestore authorizes writes using Firebase workspace membership. A modified client or direct Firestore SDK request can bypass the UI role check. Do not treat the current PIN flow as an authorization boundary.

The highest-risk items require a coordinated migration to trusted backend authorization. The changes in this branch address deterministic client-side defects without weakening or replacing the current Firestore rules in a way that would unexpectedly disable existing staff workflows.

## Findings

### F-01 — Owner PIN is readable by every workspace member
- Severity: Critical
- Evidence:
  - `firestore.rules:255-257` permits workspace document reads to any signed-in workspace member.
  - `firestore.rules:72-81` requires `ownerPin` in the workspace document.
  - `LivingOpsViewModel.kt:299-305` compares the entered PIN locally.
- Impact: a member can read the workspace document and obtain the owner PIN. The local PIN check is not a security boundary.
- Required remediation:
  1. Remove plaintext PINs from the workspace document.
  2. Migrate owner authorization to Firebase Authentication reauthentication and/or a trusted backend.
  3. Keep authorization decisions server-side; do not return PIN hashes or PIN verification secrets to member clients.
  4. Rotate owner PINs after migration and invalidate legacy fields.

### F-02 — Staff PINs are readable by workspace members
- Severity: Critical
- Evidence:
  - `firestore.rules:321-323` allows all workspace members to read/list staff documents.
  - `firestore.rules:120-131` requires `pinCode` in each staff document.
  - `LivingOpsViewModel.kt:310-320` compares the PIN locally.
- Impact: any workspace member who can read the staff collection can obtain every staff PIN, including staff assigned to other branches.
- Required remediation: move credential material into a private server-only collection or remove PIN-based staff credentials. Expose only non-secret staff profile fields to the Android client. Verify PIN/role through a callable backend with rate limits, lockout, audit logging, and secure hashing.

### F-03 — Firestore authorizes by workspace membership, not staff role or branch
- Severity: Critical
- Evidence:
  - `firestore.rules:292-318` has a non-owner room-update branch that allows member writes to operational room fields.
  - `firestore.rules:353-361` permits transaction creation by workspace members.
  - `firestore.rules:363-383` has a non-owner transaction update branch that includes void fields.
  - `firestore.rules:480-499` permits workspace members to update reservation status/notes/check-in linkage.
- Impact: app-side role checks can be bypassed by a modified client or direct API request. `assignedPropertyId` is not enforced as a server-side branch boundary in these write rules.
- Required remediation: introduce trusted backend commands for check-in, check-out, room status, reservation transitions, cash entries, discounts, and voids. Backend must derive UID, role, and branch assignment from trusted records/claims; it must not trust `actorRole`, `staffId`, `staffName`, or a client-supplied authorization label. Tighten client Firestore rules after all app write paths have migrated.

### F-04 — Room check-in and reservation transitions are not concurrency-safe
- Severity: High
- Evidence: `LivingOpsRepository.kt:463-650` constructs a write batch from a RoomEntity and optional linked reservation supplied by the caller. There is no server-side read/validate transaction checking the current room and reservation state before applying the write.
- Impact: two devices can act on stale room state and create conflicting stays or duplicate reservation check-ins.
- Required remediation: move the operation to a trusted server transaction that reads the current room and reservation, validates expected state and branch, then writes the transaction, room, reservation, and audit record atomically. Use a client-generated idempotency key persisted with the command. A Firestore client transaction is not a complete replacement for the server command because offline transactions cannot provide the required offline-first semantics.

### F-05 — KTP local queue was marked SYNCED before Firestore metadata writes completed
- Severity: High
- Evidence in baseline: `NetworkSyncMonitor.kt` wrote local `SYNCED` state before the transaction/room metadata updates and did not await those update tasks.
- Impact: local queue could report success while remote metadata remained pending or failed.
- Branch remediation: upload file, commit transaction and room metadata in one awaited Firestore batch, and only then mark the local queue row `SYNCED`. Cancellation is rethrown rather than swallowed.

### F-06 — KTP items left in SYNCING could become permanently stuck after process death
- Severity: High
- Evidence in baseline: `KtpQueueDatabase.kt` pending query omitted `SYNCING`.
- Impact: a process crash after the state transition could leave an item excluded from future retry runs.
- Branch remediation: pending query now includes `SYNCING`, allowing a subsequent run to retry the deterministic Storage path.

### F-07 — KTP compressor did not enforce its advertised output-size limit and accepted an unsanitized file ID
- Severity: High
- Evidence in baseline: `KtpImageCompressor.kt` wrote the output even when the compressed bytes remained above the configured maximum; `photoId` was interpolated into a file path without validation.
- Impact: unexpectedly large identity images and unsafe path construction.
- Branch remediation: validate the ID against a strict filename-safe pattern, reject invalid/undecodable input, enforce the 148 KiB output limit, and write through a temporary file before atomic rename.

### F-08 — KTP image and queue data were not excluded from Android backup
- Severity: High
- Evidence in baseline: `AndroidManifest.xml:32-35` enables backup and references XML rules whose backup exclusions were empty.
- Impact: identity documents and queue metadata could be included in cloud backup or device transfer.
- Branch remediation: explicitly exclude `files/ktp_photos/` and `databases/livingops_ktp_queue.db` from both legacy backup rules and Android 12+ cloud/device-transfer rules. This does not replace encryption-at-rest or Storage access controls.

### F-09 — Workspace member propagation could exceed Firestore's 500-write batch limit
- Severity: High
- Evidence in baseline: `LivingOpsRepository.kt` added every room, staff, transaction, petty-cash, audit, handover, and reservation document to one WriteBatch.
- Impact: large workspaces could fail member-access propagation entirely.
- Branch remediation: split each collection's writes into chunks of 450 and await each chunk. The operation is retryable, but can be partially complete if a later chunk fails; the UI should allow safe retry.

### F-10 — Transaction input normalization hid invalid values and allowed unbounded duration input
- Severity: High
- Evidence in baseline: `LivingOpsRepository.kt` used `durationCount.coerceAtLeast(1)`, silently converted invalid durations, multiplied rate by duration without checked arithmetic, and silently clamped negative/overlarge discounts/deposits.
- Impact: unexpected financial values and possible arithmetic overflow.
- Branch remediation: require duration 1..60, validate deposit and discount, use checked multiplication/addition, and enforce transaction amount ceilings before creating the Firestore batch.

### F-11 — KTP queue rows could be created before the associated transaction write
- Severity: Medium
- Evidence in baseline: `LivingOpsRepository.kt` inserted the local queue row before constructing/committing the transaction batch.
- Impact: a rejected transaction could leave an orphaned KTP upload with no matching transaction.
- Branch remediation: enqueue after the transaction batch has been accepted locally/server-side. A remaining limitation is that a local Room failure after Firestore accepts the transaction can still leave the photo file without a queue row; this requires a durable local command/outbox design to eliminate completely.

### F-12 — Unknown enum values default to operationally permissive states
- Severity: Medium
- Evidence: `DomainModels.kt:14-27` maps unknown room status to `SIAP_HUNI`; similar parsers default unknown payment/transaction/reservation values to normal states.
- Impact: corrupted or newer-schema data may be presented as a valid/available room or a normal payment state.
- Required remediation: use explicit UNKNOWN/UNRECOGNIZED states or parsing results and block critical actions when data cannot be interpreted.

### F-13 — Financial summary clamps negative cash to zero
- Severity: Medium
- Evidence: `LivingOpsViewModel.kt` calculates cash drawer balance using `coerceAtLeast(0L)`.
- Impact: a cash shortage can be hidden instead of displayed as a negative discrepancy. Confirm the intended accounting semantics before changing the formula.
- Required remediation: separate expected cash, actual cash, transfers, deposits, and discrepancy. Never erase a negative balance in the presentation model.

### F-14 — Storage rules are not present in the repository
- Severity: High / audit gap
- Evidence: no `storage.rules` file exists at repository root.
- Impact: the deployed Firebase Storage authorization policy cannot be reviewed or reproduced from source control. This does not prove that the deployed project has no rules.
- Required remediation: export the deployed Storage rules, commit them as `storage.rules`, add emulator tests, and enforce workspace/branch authorization. Avoid storing permanent download URLs for identity documents; prefer authenticated reads or short-lived server-issued access.

### F-15 — Local KTP queue is not partitioned by Firebase user
- Severity: High
- Evidence: `KtpQueueDatabase.kt` queries all pending records without a UID filter; `NetworkSyncMonitor.kt` processes them whenever any Firebase user is signed in.
- Impact: after switching accounts on one device, a different signed-in user may attempt to upload a prior user's queued identity document. Firestore rules may reject metadata writes, but Storage authorization cannot be verified from this repository.
- Required remediation: add an authenticated UID/tenant owner to queue rows, migrate Room schema safely, scope all queue reads and counts to that UID, and verify the current user still belongs to the workspace before uploading. Treat pre-migration rows as quarantined until their owner can be established.

## Changes already made in this branch

1. `NetworkSyncMonitor.kt`
   - Requires INTERNET and VALIDATED network capabilities.
   - Commits room/transaction KTP metadata in one awaited batch.
   - Marks local KTP item SYNCED only after remote metadata commit succeeds.
   - Rethrows coroutine cancellation.
2. `KtpQueueDatabase.kt`
   - Includes interrupted SYNCING rows in the retry query.
3. `KtpImageCompressor.kt`
   - Validates photo IDs, validates decoded dimensions, enforces the 148 KiB cap, and uses temporary-file replacement.
4. `backup_rules.xml` and `data_extraction_rules.xml`
   - Exclude KTP image files and the KTP queue database from cloud backup and device transfer.
5. `LivingOpsRepository.kt`
   - Chunks member-propagation writes to 450 operations.
   - Rejects non-owner access propagation instead of silently returning success.
   - Validates transaction duration, deposit, discount, rates, and checked arithmetic.
   - Queues KTP metadata after the transaction write has been accepted.

## Required next phases

### Phase 2 — Trusted authorization and data migration
- Implement callable backend commands and tests before tightening client rules.
- Migrate owner/staff PIN fields out of client-readable documents.
- Add server-derived staff role and branch authorization.
- Migrate legacy clients and data; rotate credentials.
- Add Storage rules and emulator tests.
- Partition and migrate the local KTP queue by Firebase UID.

### Phase 3 — Transaction consistency
- Server-side atomic check-in/check-out/extension/reservation transitions.
- Idempotency keys and duplicate-command tests.
- Append-only financial ledger and reversal entries for voids.
- Validate all monetary calculations on the server.
- Add concurrency tests using two simulated clients.

### Phase 4 — Verification
- Run Android unit tests, instrumentation tests, Gradle lint, and release build.
- Run Firestore and Storage emulator tests.
- Test offline/online transitions, process death during upload, account switching, and retry after partial failure.
- Review generated APK permissions, backup behavior, and data-at-rest controls.

## Verification status

The changes above are source edits only. No Gradle build, unit test, emulator test, Firebase deployment, or production data migration has been run from this environment. Do not deploy the branch or treat the critical authorization findings as resolved until the trusted backend migration and tests are complete.

## Secrets policy

No API keys, Firebase configuration, signing credentials, `.env` files, or secrets were intentionally read or modified as part of this remediation.
