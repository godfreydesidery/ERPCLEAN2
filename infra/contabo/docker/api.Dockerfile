# OrbixERP API image: the Spring Boot jar on a Java 21 runtime. Nothing is built here - the jar
# comes from the release build (GitHub Actions "ERP release build"), already tested.
#
# Build context = a release folder:  api/orbixerp.jar  RELEASE.txt
#   docker build -f infra/contabo/docker/api.Dockerfile -t ghcr.io/<owner>/orbixerp-api:<version> <release-folder>
#
# Settings come from the environment (Coolify: OrbixERP -> <instance> -> Environment Variables).
# The container internals (ports 8081/9090, listen address, key paths) are fixed in the Coolify
# compose file, not here, so one image serves every instance.
#
# Ubuntu-based (glibc) Java, not the -alpine (musl) variant. Measured 2026-12-20 on the Contabo
# server, same 1.13.0 jar, same settings, same database copy: this image started in 137 s with 9%
# of its CPU in the kernel; the Alpine image took 193 s with 31% in the kernel. Spring's
# multi-threaded start-up is slower on musl. The image has wget and curl for the health checks.
FROM eclipse-temurin:21-jre

ENV TZ=Africa/Dar_es_Salaam \
    JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseG1GC -Duser.timezone=Africa/Dar_es_Salaam"

WORKDIR /app
COPY api/orbixerp.jar /app/orbixerp.jar
COPY RELEASE.txt /app/RELEASE.txt

# 8081 = API, 9090 = health/metrics (management port; never published beyond 127.0.0.1)
EXPOSE 8081 9090

# Readiness includes the database. start-period covers Flyway migrations on a large database.
HEALTHCHECK --interval=30s --timeout=5s --start-period=900s --retries=3 \
  CMD wget -qO- http://127.0.0.1:9090/actuator/health/readiness >/dev/null || exit 1

# JAVA_OPTS (memory, time zone) is a Coolify setting; exec so Java gets the stop signal.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/orbixerp.jar"]
