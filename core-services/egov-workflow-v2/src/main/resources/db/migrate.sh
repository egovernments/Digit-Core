#!/bin/sh


# Use `tr` to replace commas with spaces for portability in `sh`
for schemaname in $(echo "$schemas" | tr ',' ' ')
do
           -table="$SCHEMA_TABLE" \
           -user="$FLYWAY_USER" \
           -password="$FLYWAY_PASSWORD" \
           -locations="$FLYWAY_LOCATIONS" \
           -baselineOnMigrate=true \
           -outOfOrder=true \
done
