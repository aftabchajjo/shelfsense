# Step 1: build the app with Maven
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
# Use Google's Maven Central mirror first to avoid 429 rate limits on shared cloud builders (with fallback to default Central)
RUN printf '<settings><mirrors><mirror><id>google-maven-central</id><name>GCS Maven Central mirror</name><url>https://maven-central.storage-download.googleapis.com/maven2</url><mirrorOf>central</mirrorOf></mirror></mirrors></settings>\n' > /tmp/settings.xml \
 && (mvn -B -q -DskipTests -s /tmp/settings.xml package || (sleep 5 && mvn -B -q -DskipTests package))

# Step 2: run it on a small Java image
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
# Keeps Java within the 512 MB of the free Render plan
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
EXPOSE 10000
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
