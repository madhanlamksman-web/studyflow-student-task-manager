# ---- Build stage: compile with Maven + Java 21 ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml settings.xml ./
COPY src ./src
# Generate PWA PNG icons (192/512) from the icon design at build time,
# so they exist in the deployed app even though binary files are not
# carried by the text-only GitHub snapshot upload.
COPY scripts/GenerateIcons.java ./scripts/GenerateIcons.java
RUN java scripts/GenerateIcons.java src/main/resources/static
# No dependency:go-offline step: it downloads every plugin/dependency
# up front and repeatedly failed whole Render deploys (Singapore)
# when Maven Central downloads flaked, even for good commits.
# Even plain `mvn package` then failed 3/3 attempts from Singapore
# (2026-12-28) while the same commit built fine in Virginia, so the
# Singapore builder's route to repo.maven.apache.org is the problem,
# not the code. Fix: download through Google's official Maven Central
# mirror (settings.xml), fall back to plain Central on later attempts,
# keep build heap small for the free builder, and retry with pauses.
ENV MAVEN_OPTS="-Xmx512m -XX:MaxMetaspaceSize=256m"
RUN for i in 1 2 3 4 5; do \
      if [ "$i" -le 3 ]; then SETTINGS="-s settings.xml"; else SETTINGS=""; fi; \
      mvn -B $SETTINGS -DskipTests \
        -Dmaven.wagon.http.connectionTimeout=30000 \
        -Dmaven.wagon.http.readTimeout=120000 \
        -Dmaven.wagon.http.retryHandler.count=3 \
        package && break; \
      if [ "$i" = "5" ]; then echo "Maven build failed after 5 attempts"; exit 1; fi; \
      echo "Maven attempt $i failed, retrying in 20s..."; sleep 20; \
    done

# ---- Run stage: small JRE image ----
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/student-task-manager.jar app.jar
RUN useradd --system --home /app studyflow && chown -R studyflow /app
USER studyflow
EXPOSE 8080
# DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET and PORT
# are provided by the hosting platform / docker-compose.
# Tuned for Render free 512 MB: heap ~55% leaves room for metaspace,
# code cache, thread stacks, direct buffers and multipart uploads.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=55", "-XX:InitialRAMPercentage=40", \
  "-XX:MaxMetaspaceSize=160m", "-XX:ReservedCodeCacheSize=64m", "-Xss512k", \
  "-XX:+UseSerialGC", "-XX:MaxDirectMemorySize=64m", "-jar", "app.jar"]
