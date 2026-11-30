FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /work/backend
COPY backend/ ./
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -B -DskipTests package

FROM postgres:17.11-alpine@sha256:e5d2edd28b1f8d40a0a6c0c9cdc545b19b56a0d5d88f94bc11a97d970d4700d0 AS postgres-client
FROM eclipse-temurin:25-jre-alpine AS runtime
# Preserve the existing backup clients, without shipping the PostgreSQL server.
RUN apk add --no-cache krb5-libs libldap libssl3 libcrypto3 lz4-libs zstd-libs zlib libedit
COPY --from=postgres-client /usr/local/bin/pg_dump /usr/local/bin/pg_restore /usr/local/bin/createdb /usr/local/bin/dropdb /usr/local/bin/psql /usr/local/bin/
COPY --from=postgres-client /usr/local/lib/libpq.so* /usr/local/lib/
ENV LD_LIBRARY_PATH=/usr/local/lib
RUN pg_dump --version && pg_restore --version && createdb --version && dropdb --version && psql --version
WORKDIR /app
COPY --from=build /work/backend/target/orbita-0.0.1-SNAPSHOT.jar /app/orbita.jar
RUN mkdir -p /var/lib/orbita/backups /usb && chown -R 65534:65534 /app /var/lib/orbita /usb
USER 65534:65534
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/orbita.jar"]
