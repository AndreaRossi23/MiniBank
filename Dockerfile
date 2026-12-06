# Stage 1: build con Maven (immagine pesante, serve solo per compilare)
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /app
COPY pom.xml .
# Le dipendenze in un layer separato: se cambia solo il codice non si riscaricano.
# Lezione 23: in più una CACHE di BuildKit per ~/.m2, che sopravvive tra un build e l'altro:
# quando cambia il pom si scaricano solo le dipendenze nuove, non tutte (da minuti a secondi)
RUN --mount=type=cache,target=/root/.m2 mvn -q dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q clean package -DskipTests

# Stage 2: esecuzione con una JRE leggera (niente Maven, niente sorgenti)
FROM eclipse-temurin:25-jre
# Lezione 24: curl per l'healthcheck del container (la JRE non lo include)
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080 9091
# La JVM legge i limiti del container: con MaxRAMPercentage usa il 75% della memoria assegnata al container
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
# Lezione 24: Docker (e docker compose --wait) sanno quando l'app è davvero PRONTA, non solo avviata
HEALTHCHECK --interval=10s --timeout=5s --start-period=90s --retries=10 CMD curl -fs http://localhost:9091/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
