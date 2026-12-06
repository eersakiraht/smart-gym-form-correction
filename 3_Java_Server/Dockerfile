# ---------- build: compile the plain Java sources ----------
FROM eclipse-temurin:17-jdk AS build
WORKDIR /build
ADD https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/8.4.0/mysql-connector-j-8.4.0.jar lib/mysql-connector-j.jar
COPY src ./src
RUN mkdir classes && javac -d classes $(find src -name "*.java")

# ---------- run ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/classes ./classes
COPY --from=build /build/lib ./lib

# 6000/tcp  rep results from the ESP32
# 5005/udp  live angles from the ESP32
# 1099/tcp  RMI registry, 1100/tcp RMI object (trainer console)
# 6002/tcp  WebSocket for the web build (GitHub Pages)
EXPOSE 6000 5005/udp 1099 1100 6002

ENV RMI_HOSTNAME=localhost
CMD java -Djava.rmi.server.hostname=$RMI_HOSTNAME -cp "classes:lib/*" gymform.ServerMain
