FROM egovio/flyway:11.14.1-postgres

COPY ./migration/ddl /flyway/sql

COPY ./migration/dev /flyway/dev

COPY migrate.sh /usr/bin/migrate.sh

RUN chmod +x /usr/bin/migrate.sh

ENTRYPOINT ["/usr/bin/migrate.sh"]
