# EN: Two steps: compile the core, then a small image with Java, core and interface. Data in /daten.
# DE: Zwei Schritte: Kern übersetzen, dann ein kleines Image mit Java, Kern und Oberfläche. Daten in /daten.
# FR: Deux étapes : compiler le noyau, puis une petite image avec Java, noyau et interface. Données dans /daten.
FROM eclipse-temurin:21-jdk-alpine AS bau
WORKDIR /b
COPY libs libs
COPY core core
COPY linux/Main.java linux/Main.java
RUN javac -encoding UTF-8 --release 11 -cp libs/android-json.jar -d out core/de/notizen/*.java linux/Main.java
FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -u 1000 notizen && mkdir /daten && chown notizen /daten
COPY --from=bau /b/out /app/core
COPY libs/android-json.jar /app/json.jar
COPY web /app/web
ENV NOTIZEN_DOCKER=1 LANG=de_DE.UTF-8
USER notizen
VOLUME /daten
EXPOSE 47800/tcp 47800/udp
HEALTHCHECK --interval=60s --timeout=5s --start-period=20s CMD wget -q -O /dev/null http://127.0.0.1:47800/login.html || exit 1
CMD ["java", "-Xmx256m", "-XX:+UseSerialGC", "-cp", "/app/core:/app/json.jar", "de.notizen.Main", "/daten", "/app/web"]
