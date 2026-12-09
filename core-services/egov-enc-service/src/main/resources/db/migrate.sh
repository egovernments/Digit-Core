#!/bin/sh
# Pin the schema: with a search_path like 'health, public' Flyway would create empty key tables in the first schema
SCHEMA=${SCHEMA_NAME:-public}
SCHEMA=${SCHEMA%%,*}

flyway -url=$DB_URL -defaultSchema=$SCHEMA -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true -ignoreMigrationPatterns='*:missing,*:future' migrate
