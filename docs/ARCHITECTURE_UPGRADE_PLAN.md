# AiStudio Guest House — Architecture Upgrade

## Guardrails

1. Preserve existing user-visible workflows and Firestore document contracts during the first refactoring passes.
2. Work on feature-sized changes; do not rewrite all screens or the repository in one pass.
3. Keep the current Firebase providers and Room database behavior until replacement paths have parity tests.
4. Do not read, rewrite, rotate, or move API keys, Firebase configuration, signing credentials, or other secrets as part of architecture work.
5. Do not claim an offline-first guarantee until local persistence, retry, conflict handling, and process-death recovery are tested for each operation.

## Current baseline (static source review)

- Single Android application module: `:app`.
- Kotlin + Jetpack Compose UI and Navigation Compose.
- `MainActivity.kt` currently composes the authenticated application and creates the sync monitor, Firestore provider, repository, and ViewModel factory.
- `LivingOpsViewModel` owns state and commands for several domains: workspaces, rooms, staff, transactions, petty cash, audit logs, handovers, reservations, role sessions, financial summary, and KTP queue.
- `LivingOpsRepository` directly maps Firestore snapshots to domain models and performs Firestore writes for multiple domains.
- Room currently persists the KTP upload queue only.
- Firestore persistent cache is enabled by `FirestoreProvider`; this is useful cache behavior but is not equivalent to an app-owned Room source of truth.
- Compose screens expose callback-driven APIs, which should be retained during the initial ViewModel and repository extraction to avoid UI behavior changes.

## Target architecture

```text
Compose Screens
  -> Screen ViewModels / UI State
    -> Domain use cases (incremental extraction)
      -> Repository interfaces
        -> Repository implementations
          -> Local data sources (Room / DataStore)
          -> Remote data sources (Firestore / Storage)
      -> Sync coordinator / durable outbox
```

### Package direction

- `core/`: dispatchers, result/error primitives, clock and ID abstractions.
- `data/local/`: Room database, DAO, entities, migrations.
- `data/remote/`: Firebase adapters and remote DTO mapping.
- `data/repository/`: repository contracts and implementations.
- `data/sync/`: network observation, WorkManager scheduling, retry and conflict policy.
- `domain/`: use cases and domain-level validation.
- `ui/<feature>/`: feature screens, state holders, and UI models.
- `di/`: application dependency composition.

Do not move every existing file immediately. Introduce these boundaries only when a feature is being changed.

## Delivery phases

### Phase 1 — Dependency composition and baseline
- Extract dependency construction from Composables into `LivingOpsAppContainer`.
- Preserve existing provider singletons, Room database name, repository constructor behavior, and ViewModel lifecycle.
- Add architecture documentation and a regression checklist.
- Verify compilation and run existing unit tests before further extraction.

### Phase 2 — ViewModel decomposition
- Keep `LivingOpsViewModel` as a compatibility facade initially.
- Extract feature state holders in this order: workspace/session, room operations, reservations, transactions/cash, then staff/owner administration.
- Use immutable feature UI state and `StateFlow`; retain current callback behavior while wiring the new state holders.
- Keep one-time messages/events separate from durable screen state.
- Avoid changing financial formulas in this phase.

### Phase 3 — Repository boundaries
- Introduce interfaces for workspace, room, reservation, transaction, and staff data.
- Split Firestore implementation by domain without changing collection names or serialized field names.
- Move Firestore document-to-domain mapping into remote mappers.
- Preserve snapshot metadata such as pending writes.
- Add contract tests for query ordering, filtering, and serialization.

### Phase 4 — Offline-first foundation
- Design Room entities and DAOs per operational domain, with explicit migrations.
- Make UI observe local database flows; remote updates reconcile into local storage.
- Add durable command/outbox records with operation IDs, UID/workspace scope, retry count, timestamps, and terminal states.
- Use WorkManager for deferrable background sync and network constraints.
- Define conflict rules per operation; do not blindly apply last-write-wins to room occupancy or financial records.
- Keep Firebase cache enabled during migration, then evaluate it after parity and recovery tests.

### Phase 5 — Compose performance
- Split large screens by feature and UI responsibility.
- Use stable keys in lazy lists and immutable UI models.
- Hoist only state shared across components; keep transient field state local.
- Avoid collecting unrelated high-volume streams at the root navigation level.
- Add paging only to genuinely large histories; do not add it to small fixed room boards without evidence.
- Measure recomposition and frame performance before optimizing.

### Phase 6 — Scalability and reliability
- Add query limits/cursors to histories and audit logs.
- Avoid loading complete collections for summary screens as data grows; introduce aggregate documents or trusted backend projections where appropriate.
- Bound concurrent sync work and use exponential backoff with jitter.
- Add idempotency for all write commands and concurrency protection for room/reservation transitions.
- Add structured telemetry without logging guest identity data or secrets.

## Regression gates

Each phase must pass:
- Existing build and unit tests.
- Login, owner/staff role selection, workspace join/create.
- Room board filters and room state changes.
- Check-in, extension, check-out, and receipt/reprint.
- Reservation create, update, check-in, cancellation, and no-show.
- Transactions, petty cash, shift handover, and financial summary.
- Offline create/update, reconnect, retry, process death, and account switching.
- KTP capture, local queue, upload, metadata update, and failure recovery.

## Known risks and non-goals

- The previous security hardening branch is still a draft and contains critical authorization findings. Architecture refactoring does not resolve plaintext PIN exposure or server-side role/branch authorization.
- KTP queue ownership by Firebase UID remains a required migration.
- No Firebase rules or production data migrations should be deployed as part of Phase 1.
- No secrets or Firebase configuration files should be inspected or modified.
- Performance improvements must be backed by measurements, not assumptions.

## Phase 1 verification status

The dependency-composition extraction is a source refactor only. It must be built and regression-tested in CI or a local Android environment before the phase is considered complete.
