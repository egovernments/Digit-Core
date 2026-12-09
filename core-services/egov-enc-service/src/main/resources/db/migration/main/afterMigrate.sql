-- Mark the removed V20180607185601 (DROP TABLE + CREATE) as applied once the key tables exist,
-- so an older enc db image with -outOfOrder=true never runs its DROP TABLE on these keys.
-- A row that 'flyway repair' marked as DELETED does not count as applied.
INSERT INTO ${flyway:table} (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success)
SELECT r.next_rank, '20180607185601', 'eg enc', 'SQL', 'V20180607185601__eg_enc.sql', -710801463, current_user, now(), 0, true
FROM (SELECT COALESCE(MAX(installed_rank), 0) + 1 AS next_rank FROM ${flyway:table}) r
WHERE to_regclass('eg_enc_symmetric_keys') IS NOT NULL
  AND to_regclass('eg_enc_asymmetric_keys') IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM ${flyway:table} s
    WHERE s.version = '20180607185601' AND s.type = 'SQL' AND s.success
      AND NOT EXISTS (SELECT 1 FROM ${flyway:table} d
                      WHERE d.version = s.version AND d.type = 'DELETE' AND d.installed_rank > s.installed_rank));
