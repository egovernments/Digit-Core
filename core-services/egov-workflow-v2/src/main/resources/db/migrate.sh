#!/bin/sh

# One Flyway run per schema in SCHEMA_NAME (comma separated); defaults to public
schemas=${SCHEMA_NAME:-public}

# DB_URL may already carry a query string, for example ?sslmode=disable
case "$DB_URL" in
    *\?*) schemasetter="&currentSchema=" ;;
    *)    schemasetter="?currentSchema=" ;;
esac

# Use `tr` to replace commas with spaces for portability in `sh`
for schemaname in $(echo "$schemas" | tr ',' ' ')
do
    echo "Migrating schema : ${schemaname}"
    flyway -url="${DB_URL}${schemasetter}${schemaname}" \
           -table="$SCHEMA_TABLE" \
           -user="$FLYWAY_USER" \
           -password="$FLYWAY_PASSWORD" \
           -locations="$FLYWAY_LOCATIONS" \
           -baselineOnMigrate=true \
           -outOfOrder=true \
           migrate || exit $?
done
