# Stage 3 — Callable handler + Firestore Emulator

Anchor: source implementation at `dd3f5d69b10a3eb2a8fb31f0c7bc430e5644720f`.
The test harness is added as a follow-up on the same PR branch. It targets only the named
Firestore database:

`ai-studio-android-livingop-0ca53950-c968-4a57-80b8-5fc7d5ea5f00`

## Run

Requirements: Node.js 20, npm dependencies installed, Firebase CLI authenticated/available
locally (no project credentials are needed for the demo emulator project).

From repository root:

```bash
npm --prefix functions ci
firebase emulators:exec --only firestore --project demo-aistudio-guest-house \
  "FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 npm --prefix functions run test:emulator"
```

Equivalent manual sequence:

```bash
firebase emulators:start --only firestore --project demo-aistudio-guest-house
# In a second terminal, from repository root:
FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 npm --prefix functions run test:emulator
```

The test script runs TypeScript build first, then Node's built-in test runner:
`node --test test/callable-emulator.test.cjs`.

## Coverage

- Concurrent check-in: two simultaneous requests against one room; at most one may post.
- Reservation overlap: an overlapping scheduled reservation blocks check-in; adjacent
  intervals are accepted.
- Idempotency: identical replay returns the stored result; same key with changed payload
  is rejected; transaction/audit/idempotency document counts remain one.
- PIN: fifth failure triggers lockout; a subsequent attempt is rejected as resource-exhausted.
- Financial parity: discount + reservation DP + deposit + PB1 + QRIS MDR, plus exact
  ties-to-even vectors (10.5 -> 10 and 3.5 -> 4) and Ijen PB1 exemption.

The test fixtures use synthetic workspace/member/room/credential values and recursively
clean only their synthetic workspace in the emulator database. They do not connect to
production Firebase and do not invoke backfill.

## Important scope limitation

The suite invokes the exported Firebase v2 callable handler's `.run()` method directly
while using the Firestore Emulator for real transactional reads/writes. This exercises
handler validation, business logic, and Firestore transaction behavior, but bypasses the
Functions HTTPS callable transport and its platform-level Auth/App Check token enforcement.
A separate end-to-end Functions Emulator test with Auth + App Check test tokens is still
required before rollout. No production deployment or feature-flag activation is implied.

## Gate posture

- Keep `CALLABLE_P0_ENABLED=false`.
- Do not change Firestore Rules or `.github/workflows/p0-gates.yml`.
- Do not delete PIN, reversal, or audit records.
- Do not downgrade or modify KTP Room v2.
- Do not export secrets or run backfill apply.
- Keep PR #3 open and draft until emulator, Android, App Check, and staging gates have
  independent evidence.
