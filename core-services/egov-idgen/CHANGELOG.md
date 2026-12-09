# Changelog
All notable changes to this module will be documented in this file.

## 2.9.4 - 2026-12-07
- Optional cache for MDMS id-format and city-code lookups (Caffeine), so bulk ID generation does not call MDMS for every ID. Off by default (`idgen.mdms.cache.ttl.minutes=0`, env `IDGEN_MDMS_CACHE_TTL_MINUTES`); set it above 0 to turn it on, `idgen.mdms.cache.max.size=1000` caps entries. With the cache on, an MDMS id-format change can take up to the TTL to show.
- Sequence names taken from an id format must be plain SQL identifiers (optionally schema-qualified); others fail with `INVALID_SEQ_NAME`
- Upgraded tracer to 2.9.3-SNAPSHOT (correlationId and tenantId carried on Kafka messages)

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
- Upgraded lombok version from 1.18.8 to 1.18.22
- Upgraded org.flywaydb:flyway-core version from 6.4.3 to 9.22.3

## 2.9.1 - 2025-05-21
- Upgraded tracer version from 2.9.0 to 2.9.1
- added variables in application.properties required for opentelemetry

## 1.2.3 - 2022-01-13
- Updated to log4j2 version 2.17.1

## 1.2.2 - 2021-05-11

- TimeZone is now made configurable

## 1.2.1 - 2021-02-26

- Updated domain name in application.properties
- Added size validations
- Change the time zone to IST for date generation

## 1.2.0 - 2020-06-17

- Added typescript definition generation plugin
- Upgraded to tracer:`2.0.0-SNAPSHOT`
- Upgraded to spring boot `2.2.6-RELEASE`
- Upgraded to flyway-core `6.4.3 version`

## 1.1.0

- Added option to auto create sequences
- Moved id generation config from DB to MDMS
- Set `autocreate.new.seq` to `true` to enable auto creation of sequences

## 1.0.0

- Base version
