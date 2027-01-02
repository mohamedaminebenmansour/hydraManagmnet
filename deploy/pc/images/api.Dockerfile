# The server already built (T441). Context: a folder with hydra.jar only. No Java is needed on the PC.
FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -u 10001 hydra && mkdir /files && chown hydra /files
COPY hydra.jar /app/app.jar
USER hydra
WORKDIR /app
ENTRYPOINT ["java", "-jar", "app.jar"]
