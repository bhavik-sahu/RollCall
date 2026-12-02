# Stage 1: Build with Maven & JDK 21
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# Stage 2: Slim Java 21 JRE runtime
FROM eclipse-temurin:21-jre-jammy AS runtime
WORKDIR /app

# Create non-root user
RUN groupadd --system rollcall && useradd --system --gid rollcall rollcall

COPY --from=build /app/target/*.jar app.jar
RUN chown rollcall:rollcall app.jar

USER rollcall

EXPOSE 8080

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -Duser.timezone=UTC"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -Dserver.port=${PORT:-8080} -jar app.jar"]
