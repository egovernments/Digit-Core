

# Changelog
All notable changes to this module will be documented in this file.

## 2.9.4 - 2026-12-04
- Security: access checks on `POST /transaction/v1/_search` (CERT-In report, CWE-639 / CWE-862 / CWE-200)
  - `tenantId` is mandatory
  - the caller must hold a role for the requested tenant, its state-level tenant or the central-instance tenant; SYSTEM users are exempt
  - the request must carry the caller's user details
  - a citizen may filter by userUuid only with their own uuid
- Security: payer mobile number, user name and email are masked in search and `_update` responses when the caller is a citizen who is not the payer; employee responses are unchanged
- New property `pg.search.authz.mode` (`off` | `log` | `enforce`, default `log`). In `log` mode searches that would be rejected are only logged; masking applies in `log` and `enforce`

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
- Upgraded org.flywaydb:flyway-core version from 5.2.3 to 9.22.3
- Upgraded org.quartz-scheduler:quartz version from 2.3.0 to 2.3.2
- Upgraded org.quartz-scheduler:quartz-jobs from 2.3.0 to 2.3.2
- Upgraded com.paytm:paytm-checksum from 2.0.0 to 1.2.1
- Upgraded lombok version from 1.18.8 to 1.18.22
- Upgraded javax.validation:validation-api version to 3.0.2
- Upgraded org.egov.services:tracer version from 2.1.1-SNAPSHOT to 2.9.0-SNAPSHOT

## 1.2.3 - 2022-01-13
- Updated to log4j2 version 2.17.1

## 1.2.2 - 2021-05-11
- Added html validations on input
- Cleaned the code for any instance of printing stack trace

## 1.2.1 - 2021-02-26
- Updated domain name in application.properties

## 1.2.0 - 2020-10-20
- Added support to make payment by other than the owner/citizen.

## 1.1.0 - 2020-06-19
- Added typescript definition generation plugin
- Upgraded to `tracer:2.0.0-SNAPSHOT`
- Upgraded to spring boot `2.2.6-RELEASE`
- Upgraded to flyway-core `5.2.3`
- Deleted `Dockerfile` and `start.sh` as it is no longer in use
- Integration with new collection service

## 1.0.0

- Base version
