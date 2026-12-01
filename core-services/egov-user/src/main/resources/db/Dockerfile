FROM egovio/flyway:11.14.1-postgres@sha256:1ce19a90ad6d0c5d71c468d3a672e6944c16c44954a2a22e69d738b55ef3e48b

COPY ./migration/ddl /flyway/sql

COPY ./migration/seed /flyway/seed

COPY ./migration/dev /flyway/dev

COPY ./migration/qa /flyway/qa

COPY ./migration/test /flyway/test

COPY migrate.sh /usr/bin/migrate.sh

RUN chmod +x /usr/bin/migrate.sh

ENTRYPOINT ["/usr/bin/migrate.sh"]
