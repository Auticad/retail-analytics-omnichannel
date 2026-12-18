# --- Stadio 1: build con Maven e JDK 21. Maven scarica anche Node e compila l'app React (fase 6)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY frontend ./frontend
COPY src ./src
RUN mvn -q -DskipTests package

# --- Stadio 2: immagine di esecuzione, solo JRE. Un solo JAR: API, Thymeleaf su / e React su /app/
FROM eclipse-temurin:21-jre
WORKDIR /app

# Fase 14a: l'applicazione non gira come root. UID fisso, senza shell di accesso.
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --home-dir /app --shell /usr/sbin/nologin app \
 && chown app:app /app
COPY --chown=app:app --from=build /app/target/retail-analytics-*.jar app.jar
USER app

# Memoria della JVM: percentuale della memoria del container. Vale solo se il container ha un limite
# (mem_limit nel compose); senza limite la percentuale si applica alla memoria dell'intero Docker.
# Valore provvisorio, da confermare con "docker stats" dopo il primo avvio. Sovrascrivibile con JAVA_OPTS.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70.0"
ENV TZ=Europe/Rome

EXPOSE 8081

# Fase 14a: controllo di salute sull'endpoint pubblico /actuator/health (GET senza accesso, vedi SecurityConfig).
# 127.0.0.1 e non localhost, per non dipendere da come si risolve IPv6. curl esiste nell'immagine (verificato il 14/12).
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD curl -fsS http://127.0.0.1:8081/actuator/health > /dev/null || exit 1

# exec: la JVM diventa il processo principale e riceve i segnali di arresto.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
