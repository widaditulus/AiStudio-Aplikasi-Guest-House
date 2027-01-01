# Callable Functions — P0

Functions initialize Admin Firestore with the exact Android named database ID:
`ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00`.

## Required membership migration

Before enabling any callable for production, provision:
`workspaces/{workspaceId}/members/{firebaseAuthUid}`
with `{ uid, role: "STAFF"|"MANAGER", assignedPropertyId, staffId, active: true }`. `staffId` must be an explicitly reviewed mapping to the legacy staff profile ID; it cannot be inferred safely from the current shared `memberUids` fields.
Owner authorization uses `workspaces/{workspaceId}.ownerUid`. Client-supplied role, actor name, and owner approval are never authorization inputs.

## Callable contracts

- `verifyPin({workspaceId, actorKey, pin})`: Owner uses actorKey `owner`; non-owner actorKey must equal auth UID. On successful legacy verification, a scrypt hash and random salt are written to `pinCredentials/{actorKey}`. Legacy plaintext is not deleted by this function.
- `voidTransaction({workspaceId, transactionId, reason, idempotencyKey})`: Owner only. Marks original transaction `status: "VOIDED"`, creates `reversals/void_{transactionId}`, and stores an idempotency result.
- `recordRoomTransaction({workspaceId, roomId, propertyId, txType, packageType, durationCount, guestName, guestPhone, depositAmount, discountAmount, paymentMethod, reservationId?, idempotencyKey})`: validates membership and property assignment, rereads room/reservation, checks scheduled reservation overlaps, and writes transaction + room + reservation + audit + idempotency atomically.

## Idempotency and audit schema

`idempotency/{key}`: `{ payloadHash, result, operation, createdByUid, createdAt }`.
Same key + same payload replays the stored result. Same key + different payload is rejected.

`audit_logs/{id}`: `{ createdByUid, actorUid, actorRole, actionType, targetRef, details, createdAt }`.
`pinCredentials/{actorKey}`: `{ algorithm: "scrypt", salt, hash, migratedAt, migratedFromLegacy }`.
Rate state is server-only at `pinRateLimits/{uid}`.

## Important gates / known integration gaps

- App Check is enforced; configure and test the production App Check provider before rollout.
- Membership documents are not provisioned by the current Android schema. Do not enable callables until a trusted membership migration exists.
- Current transaction implementation has a legacy financial calculation: PB1 is 10% for Pulosari/Studio and 0% for Ijen; QRIS MDR is 0.7% of (payable room charge + deposit); deposit and discount are not otherwise reinterpreted here. Verify this contract against current production config before deployment.
- Current legacy check-in UI supports offline writes. Callable writes require connectivity. Keep feature flags off until the UI explicitly handles offline rejection and the idempotency key is durably persisted before first attempt.
- PIN migration here is lazy on successful verification. Existing staff profile IDs are not Firebase UIDs; a secure UID-to-staff mapping must be migrated into member documents first.
- No Firestore rules are tightened by this change. Do not remove legacy PIN fields until migration completeness is independently verified.
- Functions must be tested against the named Firestore emulator configuration and concurrent calls before production deploy.
