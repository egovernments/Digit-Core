#!/bin/bash
# No SCHEMA_NAME but DB_URL already names a schema: use DB_URL as it is, like master
if [[ -z "$SCHEMA_NAME" && $DB_URL == *currentSchema=* ]]; then
    flyway -url="$DB_URL" -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate
    exit $?
fi
baseurl=$DB_URL
schemasetter="?currentSchema="
# a DB_URL that already has query params needs '&', not a second '?'
[[ $baseurl == *\?* ]] && schemasetter="&currentSchema="
# unset or empty SCHEMA_NAME means the default schema, as before
schemas=${SCHEMA_NAME:-public}
echo "the schemas : $schemas"
for schemaname in ${schemas//,/ }
do
    echo "the schema name : ${schemaname}"
    # stop at the first failing schema so the pod does not report success
    flyway -url="${baseurl}${schemasetter}${schemaname}"  -table=$SCHEMA_TABLE -user=$FLYWAY_USER -password=$FLYWAY_PASSWORD -locations=$FLYWAY_LOCATIONS -baselineOnMigrate=true -outOfOrder=true migrate || { rc=$?; echo "flyway failed for schema ${schemaname}"; exit $rc; }
done
