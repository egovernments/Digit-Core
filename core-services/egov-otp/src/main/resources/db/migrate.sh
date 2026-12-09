#!/bin/bash

# No SCHEMA_NAME but DB_URL already names a schema: use DB_URL as it is, like master
if [[ -z "$SCHEMA_NAME" && $DB_URL == *currentSchema=* ]]; then
    flyway -url="$DB_URL" -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate
    exit $?
fi

# one Flyway run per schema in SCHEMA_NAME (comma separated); public when it is empty
read -ra schemas <<< "${SCHEMA_NAME//,/ }"
[ ${#schemas[@]} -eq 0 ] && schemas=(public)

# DB_URL may already have query parameters
case "$DB_URL" in *\?*) separator='&' ;; *) separator='?' ;; esac

for schemaname in "${schemas[@]}"
do
    echo "migrating schema: $schemaname"
    flyway -url="${DB_URL}${separator}currentSchema=${schemaname}" -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate || exit $?
done
