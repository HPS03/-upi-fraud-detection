# ---- Build stage ------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Copy the pom first and resolve dependencies in their own layer. Source edits
# then reuse the cached layer instead of re-downloading every dependency.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

# ---- Runtime stage ----------------------------------------------------------
# A JRE-only image: no compiler or Maven at runtime, so a smaller image and a
# smaller attack surface.
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Do not run as root inside the container.
RUN addgroup -S app && adduser -S app -G app
USER app

COPY --from=build /build/target/fraud-detector-*.jar app.jar

EXPOSE 8080
# Size the heap from the container's memory limit instead of the host's RAM.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
