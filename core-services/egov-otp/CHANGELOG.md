# Changelog
All notable changes to this module will be documented in this file.

## 2.9.3 - 2026-03-16
- Upgraded Spring Boot version from 3.2.2 to 3.4.5 to fix HIGH/CRITICAL CVEs
- Upgraded tracer, services-common, mdms-client, enc-client library versions
- Upgraded PostgreSQL driver from 42.7.1 to 42.7.4
- Removed hardcoded log4j2.version override (now managed by Spring Boot)
- Central instance support, off by default: token queries use the schema from the tenantId (`IS_ENVIRONMENT_CENTRAL_INSTANCE`), and `migrate.sh` runs Flyway once per schema in `SCHEMA_NAME`
- With no `SCHEMA_NAME`, `migrate.sh` runs Flyway on `DB_URL` as on master

## 2.9.1 - 2025-05-21
- Upgraded tracer version from 2.9.0 to 2.9.1
- added variables in application.properties required for opentelemetry

## 2.9.0 - 2024-02-29
- Upgraded spring boot version from 2.2.13.RELEASE to 3.2.2
- Upgraded java version from 1.8 to 17
- Upgraded postgresql version from 9.4.1212 to 42.7.1
- Upgraded lombok version from 1.18.8 to 1.18.22
- Upgraded org.flywaydb:flyway-core version from 6.4.3 to 9.22.3
- Upgraded org.egov.services:tracer version from 2.0.0-SNAPSHOT to 2.9.0-SNAPSHOT

## 1.2.3 - 2023-03-15
- Removed Database timezone dependency

## 1.2.2 - 2022-01-13
- Updated to log4j2 version 2.17.1

## 1.2.1 - 2021-05-11

- Added size validation.

## 1.2.0 - 2020-06-16

- Added typescript definition generation plugin
- Upgraded to tracer `2.0.0-SNAPSHOT`
- Upgraded to spring boot `2.2.6-RELEASE`
- Upgraded to flyway-core `6.4.3 version`

## 1.1.0

- Added encryption of generated OTP
- `egov.otp.encrypt` can be used to disable encryption. Default and recommended value is `true`
- OTP validation will validate any valid OTP

## 1.0.0

- Base version
