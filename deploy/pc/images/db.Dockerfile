# PostgreSQL with the limited user of the application, made at the first start (deploy/real/db/10-app-role.sh).
FROM postgres:16-alpine
COPY 10-app-role.sh /docker-entrypoint-initdb.d/10-app-role.sh
