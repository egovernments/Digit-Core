#!/bin/sh
# Pin the schema: with a search_path like 'health, public' Flyway would create empty key tables in the first schema
SCHEMA=${SCHEMA_NAME:-public}
SCHEMA=${SCHEMA%%,*}
DEFAULT_SCHEMA="-defaultSchema=$SCHEMA"
# No SCHEMA_NAME but DB_URL already names a schema: let DB_URL decide, like master
if [ -z "$SCHEMA_NAME" ]; then
    case "$DB_URL" in *currentSchema=*) DEFAULT_SCHEMA="" ;; esac
fi

flyway -url=$DB_URL $DEFAULT_SCHEMA -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true -ignoreMigrationPatterns='*:missing,*:future' migrate
