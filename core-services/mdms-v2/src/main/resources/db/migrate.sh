#!/bin/bash
# No SCHEMA_NAME: run Flyway on DB_URL as it is, exactly like master
if [[ -z "$SCHEMA_NAME" ]]; then
    flyway -url="$DB_URL" -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate
    exit $?
fi
baseurl=$DB_URL
schemasetter="?currentSchema="
# a DB_URL that already has query params needs '&', not a second '?'
[[ $baseurl == *\?* ]] && schemasetter="&currentSchema="
schemas=$SCHEMA_NAME
echo "the schemas : $schemas"
for schemaname in ${schemas//,/ }
do
    echo "the schema name : ${schemaname}"
    # stop at the first failing schema so the pod does not report success
    flyway -url="${baseurl}${schemasetter}${schemaname}"  -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate || { rc=$?; echo "flyway failed for schema ${schemaname}"; exit $rc; }
done
