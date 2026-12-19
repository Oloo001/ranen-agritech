FROM eclipse-temurin:21-jre
RUN useradd --system --create-home ranen
USER ranen
WORKDIR /app
COPY target/ranen-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]