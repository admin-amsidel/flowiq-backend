# Copyright (c) 2026 IANEL Technologies. All rights reserved.
# FLOWIQ backend (Spring Boot 4, Java 21) for Render: a Docker web service built from this folder.
#   Render: New > Web Service > this repo, Root Directory "flowiq-backend", Runtime "Docker" (or use render.yaml).
#   Local:  docker build -t flowiq-backend . && docker run -p 8095:8095 --env-file .env flowiq-backend

# ---------------------------------------------------------------- build: compile and package the jar
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# the Maven wrapper and pom first, so the downloaded libraries are cached between builds
COPY mvnw pom.xml ./
COPY .mvn .mvn
# mvnw may be checked out with Windows line endings and without the executable bit
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src src
# the tests need an embedded PostgreSQL: run them in CI (./mvnw test), not in the image build
RUN ./mvnw -B -q package -DskipTests && cp target/*.jar app.jar \
    # unpack the jar into layers (libraries / app), so a code change re-uploads only the small app layer
    && java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ---------------------------------------------------------------- run: JRE only
FROM eclipse-temurin:21-jre
WORKDIR /app

# fonts: reading PDFs renders diagrams (shapes, charts) into pictures, which needs fontconfig and a basic font set;
# curl: the health check below
RUN apt-get update \
    && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core curl \
    && rm -rf /var/lib/apt/lists/* \
    # the app's own user: no login, no home of its own, a high ID that cannot clash with the image's accounts
    # (an ordinary account, not --system: system accounts must be below 1000, which is what the warning was about)
    && groupadd --gid 10001 flowiq \
    && useradd --uid 10001 --gid flowiq --no-create-home --home-dir /app --shell /usr/sbin/nologin --no-log-init flowiq

COPY --from=build /app/extracted/dependencies/ ./
COPY --from=build /app/extracted/spring-boot-loader/ ./
COPY --from=build /app/extracted/snapshot-dependencies/ ./
COPY --from=build /app/extracted/application/ ./
USER flowiq

# Render sets PORT itself; 8095 when run anywhere else
ENV PORT=8095
EXPOSE 8095
# sized for small containers (Render's 512 MB plans): heap up to 70% of the container, small thread stacks,
# serial GC (lean on one CPU), no graphics display (PDF pictures are drawn off screen)
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Xss512k -XX:+ExitOnOutOfMemoryError -Djava.awt.headless=true"

HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fs "http://localhost:${PORT}/actuator/health" > /dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher"]
