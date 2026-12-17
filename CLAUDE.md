# in2-dome-desmos-core-api

Desmos, the Blockchain Connector of the DOME Access Node: it replicates NGSI-LD entities between nodes (DLT + P2P) and
keeps the audit chain in `desmos.audit_records`. Flows and their steps: `docs/APPLICATION_FLOW.md`.

## Build and tests

- JDK 17. Always `sh ./gradlew`.
- Unit: `sh ./gradlew test`. Integration (Testcontainers: Scorpio `java-6.0.2`, PostGIS, Postgres):
  `sh ./gradlew integrationTest` (`src/integrationTest`). Checkstyle runs on all three source sets.
- Image for desmos-load: `docker build --build-arg SKIP_TESTS=true -t desmos-api:<tag> .`

## Conventions

- Conventional commits in English (`fix(sync): ...`, `feat(audit): ...`, `test(replication): ...`).
- Each version: a `## [Released]: vX.Y.Z` entry at the top of `CHANGELOG.md` and `version` in `build.gradle`, in a
  `chore(release): bump version to X.Y.Z` commit.
- PRs are squash-merged (one release per PR): `git branch --merged` cannot tell whether a branch is already in `main`.
  Instead, check whether `git merge-tree --write-tree main <branch>` returns the `main` tree.

## Audits and echoes (summary)

- Every audit write goes through `AuditChainWriter.append`, which computes `hash`/`hashLink` and serializes the chain.
- An echo is detected by comparing the hash of the Scorpio notification with the latest `RETRIEVED` for that `id`.
  Anything written to Scorpio without a prior `RETRIEVED` is treated as a local change and published as `PRODUCER`.
- `calculateSHA256` sorts the JSON keys: key order does not break echoes.
- The consistency check looks up by `0x…` while the table stores the URN: today it finds nothing and is skipped.

## Logs

- The `[audit]`, `[subscribe]`, `[p2p-sync]` and `[init]` lines are at INFO and are enough to follow a flow.
- Received notifications (`NotificationController`) are only logged at DEBUG: to count them, use the audit rows.
