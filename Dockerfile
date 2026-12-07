FROM docker:27-cli AS docker-cli

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=docker-cli /usr/local/bin/docker /usr/local/bin/docker
COPY --from=docker-cli /usr/local/libexec/docker/cli-plugins /usr/local/libexec/docker/cli-plugins
COPY target/shpaas-0.1.0-SNAPSHOT.jar app.jar
RUN docker --version && docker compose version
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
