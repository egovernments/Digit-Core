#!/bin/bash

# No SCHEMA_NAME: run Flyway on DB_URL as it is, exactly like master
if [[ -z "$SCHEMA_NAME" ]]; then
    flyway -url="$DB_URL" -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate
    exit $?
fi

# one Flyway run per schema in SCHEMA_NAME (comma separated)
read -ra schemas <<< "${SCHEMA_NAME//,/ }"

# DB_URL may already have query parameters
case "$DB_URL" in *\?*) separator='&' ;; *) separator='?' ;; esac

for schemaname in "${schemas[@]}"
do
    echo "migrating schema: $schemaname"
    flyway -url="${DB_URL}${separator}currentSchema=${schemaname}" -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate || exit $?
done
