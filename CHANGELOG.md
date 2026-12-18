# Changelog
All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Released]: v2.0.29
- Fix DEV and DEV2 rejecting the tokens of the DEV2 verifier: the `test` profile now uses its URL with the `/verifier` path, which is the issuer of its tokens since the verifier moved
- Send the dates (`iat`, `exp`, `nbf`) of the client assertion and of its verifiable presentation in seconds, as the JWT standard requires, instead of milliseconds: the next version of the verifier rejects them in milliseconds
- Support the LEARCredentialMachine in the `learcredential.machine.w3c.3` format, which has no `sub` claim: the token request identifies the node with its configured organization identifier (OPERATOR_ORGANIZATION_IDENTIFIER), which must be the did:key of the credential
- Log at startup the expiration of the LEARCredentialMachine that the verifier checks (`validUntil`) instead of the `exp` of its JWT, which can be another date
- Log a WARN at startup and before the daily synchronization when the LEARCredentialMachine has expired or has less than 30 days left
- Log why the verifier refused a token (HTTP status and error) in the line of the failed operation, and point to the LEARCredentialMachine also when the verifier answers `invalid_grant`

## [Released]: v2.0.28
- Fix the subentities written to the broker with a blockchain event or a P2P synchronization being re-notarized as PRODUCER: the broker notification of that write was taken as a local change, published to the DLT and the next synchronization announced the subentity as an entity of this node. Each subentity now gets a RETRIEVED/CONSUMER audit record with the hash of the written body before the write, so its notification is recognised as self-generated
- Stop auditing as PUBLISHED/PRODUCER, in the P2P discovery of the local entities, an entity that has no PUBLISHED record but was retrieved from another node: it is announced with its broker hash and gets no new audit record
- The subentity of a root type that comes with a blockchain event no longer gets a RETRIEVED/PUBLISHED pair chained on a previous PUBLISHED/CONSUMER record (`subentity` in the `[audit]` line); it gets the RETRIEVED record above (`implicit subentity`)
- Add a one-off backfill for the subentities written to the broker by an earlier version, enabled with BACKFILL_IMPLICIT_RETRIEVED=true (false by default): after the initial synchronization it reads every entity with a PUBLISHED/CONSUMER record and its subentities, and records an implicit RETRIEVED/CONSUMER for each subentity of a root type whose current content already appears in its audit records. A later broker notification with that content is then recognised as self-generated instead of being re-notarized as PRODUCER. Subentities with unknown content (maybe a local edit not processed yet) are skipped. It never writes to the broker, writes nothing on a second run and ends with a `[backfill] END` line with roots, subentities, skipped, up to date, inserted and failed counters; disable it again once run
- Remove the unused DELETED audit record status: no flow ever wrote it, since entity deletions are not replicated. The echo check of a broker notification now looks only for the last RETRIEVED record of the entity
- Remove the pause of the queues during a synchronization started from the backoffice: it paused a third, unused queue bean, so the publish and subscribe queues never stopped. Behaviour is unchanged

## [Released]: v2.0.27
- Write the audit records of a P2P synchronization in batches (one transaction per chunk of `audit.batch-size` records, 500 by default, configurable with AUDIT_BATCH_SIZE between 1 and 2000) instead of one read and one insert per record
- Serialize every write of the audit chain, those of the P2P synchronization and those of the broker and blockchain notifications (in memory and with a PostgreSQL advisory lock), so parallel genesis nodes, the local entities step, a discovery requested by another node and concurrent notifications no longer fork the audit chain; `created_at` is now strictly increasing for every audit record
- Bound the wait for the audit chain lock with `audit.lock-timeout` (AUDIT_LOCK_TIMEOUT, 30s by default, between 1ms and 1h)
- Add an index on `audit_records.created_at`, used by every read of the last audit record (migration V3)
- Align the Flyway PostgreSQL module with the Flyway core version managed by Spring Boot
- Remove a field shared by concurrent audit record writes that only fed a debug log line
- Fix the P2P synchronization of entity types with many related entities (product, applied-customer-billing-rate, customer-bill) failing on the node that serves them: the requested entities and their subentities are now read from the broker at most 16 at a time instead of all at once, which filled the broker connection pool
- Send each subentity once when several requested entities share it

## [Released]: v2.0.26
- Replicate individual, organization and usage entities: their TMF models have no lifecycleStatus, so the lifecycleStatus policy (GP_1) left all of them out
- Fix out of memory errors on the node that receives entities in a P2P synchronization: each entity of the response is now parsed as it arrives instead of building the whole response as a single string
- Fix P2P synchronization losing every entity of a batch when the broker rejects one of them: each entity is now written on its own, the rejected one is logged with its id, and only the written entities are audited as published
- Write at most 8 entities to the broker at the same time during a P2P synchronization
- Fix failed DLT publications being audited as PUBLISHED: the audit trail claimed a publication that never happened and the next version of the entity was chained to a hashlink that is not on the blockchain
- Add connect and response timeouts to the requests to other nodes, the broker and the DLT adapter, so a request without answer no longer hangs forever (configurable with API_CONNECT_TIMEOUT, API_RESPONSE_TIMEOUT, BROKER_RESPONSE_TIMEOUT, DLT_ADAPTER_RESPONSE_TIMEOUT and DLT_ADAPTER_PUBLICATION_TIMEOUT)
- Retry a DLT publication only when it certainly did not reach the DLT adapter, waiting between attempts, and log a publication sent without answer as of unknown outcome instead of publishing it again
- Start the publish and subscribe queues even when the initial synchronization fails, so a node no longer stops publishing and receiving because one genesis node or entity type failed at startup
- Retry the startup steps for real and bound each attempt: the broker subscription is retried while Scorpio is not up yet, and a step that may already have created a subscription is not repeated
- Keep synchronizing the other genesis nodes and entity types when one of them fails in a P2P synchronization; the synchronization is then reported as incomplete, naming the failed nodes and types
- Answer an incomplete P2P synchronization from the sync endpoint with 502 instead of 500, and log it in the sync cron job as a single warning instead of a stack trace
- Area-prefixed, summarised logs: `[p2p-sync]` START/END lines and BEGIN/DONE per entity type with local, remote, fetched, subentities, missing and invalid-integrity counters, one line per discovery and a warning for slow genesis requests; `[notif]` one line per broker notification with its outcome (the payload only at DEBUG and truncated); `[publish]` the transaction hash on success and a single error when a publication fails; `[init]` the node configuration (no secrets) and a READY line with startup time, sync result and pending queue events. Configurable with DESMOS_LOGGING_PAYLOAD_MAX_SIZE and DESMOS_LOGGING_SLOW_REQUEST_THRESHOLD
- Log every saved audit record in one line (`[audit]`): entity type and id, status, trader, the flow that saved it (broker notification, blockchain notification, P2P sync, subentity) and the start of the entity hash
- Log each blockchain event in one line (`[subscribe]`): the notified entity and whether it was created or updated, its subentities (with the hash of those without audit record), the event id, the publisher's DLT address, the data location and the duration; the per-step lines go to DEBUG
- Log each blockchain notification from a trusted DLT address when it is enqueued (`[subscribe] … (DLT Address valid) -> enqueued`), so it shows on arrival and not only once the queue stores it
- Log a blockchain notification from a DLT address outside the trusted access nodes list ("Dome Participant not found") with the DLT address, the entity type and id, the event id, the iss and the data location, instead of a generic error without details
- Log the time of the block that holds a publication, which is what the DLT adapter returns, instead of `tx=n/a`; drop the per-type startup warnings for types without local entities, already shown as `BEGIN local=0`
- Log the entities left out by the replication policies grouped per entity type and reason (one summary line per type, one warning per reason listing the ids) instead of a warning per entity; a broker notification that is not replicable is logged in one warning with the entity id and the reason

## [Released]: v2.0.25
- Fix P2P synchronization failing when the remote node does not return every requested entity
- Send one P2P discovery per genesis node instead of one per entity type

## [Released]: v2.0.24
- Fix the audit lookup that took entities replicated from other nodes for local changes and republished them

## [Released]: v2.0.23
- Fix duplicate Scorpio subscriptions

## [Released]: v2.0.22
- Fix entity type name `applied-customer-bill-rate` to `applied-customer-billing-rate`

## [Released]: v2.0.21
- Don't check lifecycleStatus for multiple entity types

## [Released]: v2.0.20
- Add integration tests

## [Released]: v2.0.19
- Fix silent loss of Publish/Subscribe queue events emitted before the workflow subscription is established (e.g. during application startup), which could leave entities like Quote unnotarized until the next P2P data sync

## [Released]: v2.0.18
- Not check lifecycleStatus for usageSpecification entity type

## [Released]: v2.0.17
- Validate compatibility with Scorpio Broker 6.0.2
- Stop retrying non-retryable 4xx responses from the Context Broker and surface the broker's error detail
- Remove unused temporal query support (`getEntitiesByTimeRange`), which was broken on Scorpio 6.x and had no callers
- Pin the Scorpio image used by integration tests to `java-6.0.2`

## [Released]: v2.0.16
- Update SBX Verifier URL by adding path '/verifier'

## [Released]: v2.0.15
Update buffers size

## [Released]: v2.0.14
- Update content type to application/ndjson
 
## [Released]: v2.0.13
- Bypass quota lifecycle-status check for P2P synchronization

## [Released]: v2.0.12
- Add quotes replication

## [Released]: v2.0.11
- Fix problem with large entities list

## [Released]: v2.0.10
- Improve logs for better debugging and monitoring of the application

## [Released]: v2.0.9
- Add logs for Verifier 403 response
- Update Gradle Sonar version

## [Released]: v2.0.8
- Update version entity validation to support three-level versioning

## [Released]: v2.0.7
- Fix type usage in policy service when it's null

## [Released]: v2.0.6
- Correct usageSpecification entity type

## [Released]: v2.0.5
- Add property validations to avoid errors when the application starts with wrong configuration
- Improve logs for better debugging and monitoring of the application
- Refactor some functions

## [Released]: v2.0.4
- Remove product order lifecyclestatus validation

## [Released]: v2.0.3
- Fix dlt subscriptions url on test and prd profiles

## [Released]: v2.0.2
- Delete reset on startup when dataSync fails

## [Released]: v2.0.1
- Improve different version error catch

## [Released]: v2.0.0
- Update EndpointConstants
- new dynamic var on api.version for versions path


## [Unreleased]
- Retry mechanism for Blockchain Adapter and Context Broker.
- Recover after a failure mechanism for Blockchain Adapter and Context Broker.
- 
## [Released]: v1.1.6
- Fix P2P sync 

## [Released]: v1.1.5
- Add new entity types to replicate.
- Update DataSync to reactive
- Added logs for time execution control

## [Released]: v1.1.4
- Desecurize "/prometheus" and "/backoffice/v1/actions/sync" endpoints.

## [Released]: v1.1.3
- Fix web buffer problems communicating with Scorpio with many entities.

## [Released]: v1.1.2
- Fix the way that Desmos detects existing entities in P2P synchronization.

## [Released]: v1.1.1
- Optimize repository query.

## [Released]: v1.1.0
- Add M2M authorization with LEARCredentialMachine.

## [Released]: v1.0.8
- Change database schema to "desmos".

## [Released]: v1.0.7
- Fix entity updates to Scorpio during the synchronization process.
- Terminate the application if startup fails to complete successfully.
- Remove hash link validation in P2P synchronization.
- Add a warning log when an entity fails to synchronize in P2P due to an invalid integrity check.

## [Released]: v1.0.6
- Fix slow synchronization

## [Released]: v1.0.5
- Check empty lifecycleStatus in the Global Policies.

## [Released]: v1.0.4
- Implemented Global Policies to validate lifecycleStatus and validFor during entity replication and synchronization.

## [Released]: v1.0.3
- Modified the entity endpoint to return the root object along with its sub-objects.
- Adjust the schedule for the Trusted Access Nodes List task to run every 5 minutes.

## [Released]: v1.0.2
- Change the update entity to allow adding new attributes to the entity.

## [Released]: v1.0.1
- Set startDateTime as non required

## [Released]: v1.0.0
- DOME Participant validation
- P2P synchronization

## [Released]: v0.6.0
- Hash intertwining between Blockchain Events.
- Hash intertwining between Transactions.

## [Released]: v0.5.0
- Create Entity subscription to Context Broker.
- Create Event subscription to Blockchain Adapter.
- Publish Entity to Context Broker.
- Publish Event to Blockchain Adapter.
- Support integration with Scorpio as Context Broker.
- Support integration with DigitelTs as Blockchain Adapter.
- Has a Docker image to run the application.
- Has a docker-compose.yml file to run the application with all the required dependencies (Context Broker and Blockchain Adapter).
- Has SonarCloud integration.
- Has GitHub Actions integration.

[release]:
