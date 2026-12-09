
# Changelog
All notable changes to this module will be documented in this file.

## 2.9.4 - 2026-12-07
- Search: `module` is optional and accepts a comma-separated list of modules; every write (`_create`, `_update`, `_upsert`, `_delete`) clears the module-less cache key and the keys of each module it wrote
- Messages for a tenant and locale are read as a stream with a fetch size, instead of loading the full list at once (heap fix)
- Out-of-memory guard: a search without `module` is refused when the tenant and locale has more than `localization.search.module.absent.max.messages` messages; Redis entries above `localization.cache.max.entry.bytes` bytes are not cached. Both are off (0) by default; HCM sets 200,000 and 10 MB
- `_upsert` goes through Kafka when `localization.upsert.async.enabled=true` (off by default) and is applied by a single-threaded batch consumer; on Kafka failure it falls back to the direct write. Topics are created at startup if absent (`localization.upsert.topic.replication.factor=1` by default). Each queued record is handled on its own: a failing record gets an error reply and does not hold up the others, and a record whose caller has already timed out is skipped
- JDBC batch inserts and updates

## 2.9.3 - 2026-03-16
- Upgraded Spring Boot version from 3.2.2 to 3.4.5 to fix HIGH/CRITICAL CVEs
- Upgraded tracer, services-common, mdms-client, enc-client library versions
- Upgraded PostgreSQL driver from 42.7.1 to 42.7.4
- Removed hardcoded log4j2.version override (now managed by Spring Boot)

## 2.9.1 - 2025-05-21
- Upgraded tracer version from 2.9.0 to 2.9.1
- added variables in application.properties required for opentelemetry

## 2.9.0 - 2024-02-29
- Upgraded spring boot version from 2.2.13.RELEASE to 3.2.2
- Upgraded java version from 1.8 to 17
- Upgraded postgresql version to 42.7.1
- Upgraded redis version to 3.2
- Upgraded org.egov.services:tracer version from 2.1.0-SNAPSHOT to 2.9.0-SNAPSHOT
- Upgraded org.flywaydb:flyway-core version from 4.1.0 to 9.22.3
- Upgraded lombok version from 1.18.8 to 1.18.22

## 1.1.3 - 2022-01-13
- Updated to log4j2 version 2.17.1

## 1.1.2 - 2021-05-11

- Added html and size valiations on input

## 1.1.1 - 2021-03-17

- Enabled localisation message search across all module based on localisation codes.

## 1.1.0 - 2020-06-22

- Added typescript definition generation plugin
- Upgraded to `tracer:2.0.0-SNAPSHOT`
- Upgraded to spring boot `2.2.6-RELEASE`
- Removed `start.sh` and `Dockerfile`
- Localisation based on code provided in the body in V2 API

## 1.0.0

- Base version
