# Changelog

All notable changes to this module will be documented in this file.

## 2.10.2 - 2026-12-07

- Brought the central-instance changes (2.10.0, 2.10.1) to master, on top of master's 2.9.3 security upgrades
- Upgraded tracer to 2.9.3-SNAPSHOT (correlationId and tenantId carried on Kafka messages)
- `migrate.sh` now runs Flyway with `-ignoreMigrationPatterns=*:missing`, so upgrading from 2.9.x needs no manual Flyway step (see README)

## 2.10.1 - 2026-07-01

- Upgraded tracer version to handle DataAccessException errors through `@ControllerAdvice`

## 2.10.0 - 2025-05-27

- Fixed Flyway migration issue by removing hardcoded `public` schema name (requires manual deletion of existing row in `public.egov_enc_service_schema`)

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

## 1.1.4 - 2023-08-11

- Central Instance Library Integration

## 1.1.3 - 2022007016

- Fixed: In a multi pod cluster, the service now checks if another deployment of the service has added a new key to the
  database,
  before throwing the key not found error.

## 1.1.2 - 2022-01-13

- Updated to log4j2 version 2.17.1

## 1.1.1 - 2021-02-26

- Updated domain name in application.properties

## 1.1.0 - 2020-06-18

- Added typescript definition generation plugin
- Upgraded to `tracer:2.0.0-SNAPSHOT`
- Upgraded to spring boot `2.2.6-RELEASE`
- Upgraded flyway version to `6.4.3`

## 1.0.0

- Base version
