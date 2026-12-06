# Stage 1: build con Maven (immagine pesante, serve solo per compilare)
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
# Le dipendenze in un layer separato: se cambia solo il codice non si riscaricano
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q clean package -DskipTests

# Stage 2: esecuzione con una JRE leggera (niente Maven, niente sorgenti)
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
