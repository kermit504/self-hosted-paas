# AGENTS.md

## Project

`shpaas` is a computer-networks homework project: a small, self-hosted PaaS inspired by Railway/Render/Heroku. It runs on an Ubuntu VM in VirtualBox and deploys user applications as Docker containers. This is a 3–4 day MVP, not a production platform.

Working directory: `/home/kermit-pc/Documents/c_prog_CC/shpaas`.

## Approved architecture

- Java 17, Maven, Spring Boot 3, Thymeleaf, Spring JDBC (`JdbcTemplate`), SQLite JDBC.
- No JPA/Hibernate; use explicit SQL for clarity and SQLite compatibility.
- The control plane is a Docker Compose service on the Ubuntu VM. It mounts the Docker socket (not Docker-in-Docker) and the same host data path at `/srv/shpaas/data`, so build contexts written by Java are visible to the Docker daemon.
- Each user deployment gets a generated `compose.yml` under `data/deployments/{uuid}/`; `docker compose` is the deployment engine for build/up/start/stop/restart/logs/down.
- Traefik v3.6 is the only reverse proxy. It runs in the control-plane Compose stack on the external bridge network `shpaas-proxy` and routes by hostname to user containers.
- App URLs are `http://<validated-deployment-name>.<app-domain>`. `shpaas.app-domain` defaults to `kermitweb.me`.
- User containers do not publish host ports. Each generated Compose file declares Traefik labels with the internal container port.
- `shpaas.host-data-dir` defaults to `shpaas.data-dir` for direct JVM runs. Inside Compose both are `/srv/shpaas/data`.
- Server-rendered HTML dashboard; no SPA build step.
- SQLite stores metadata only. Uploaded source trees, `.env` and `compose.yml` live under `data/deployments/{uuid}/`.
- No authentication is implemented. Bind the dashboard and Traefik to the VM/local network only; Docker socket access is equivalent to root.
- All commands are built as argument lists passed to `ProcessBuilder`; never use `sh -c`, string-concatenated shell commands, or unsanitized user input in commands.
- Docker image and container names are derived from a server-generated UUID, never from user-supplied names.
- `DockerService` owns every Docker interaction. Controllers must not invoke Docker directly.
- Docker commands cross a loopback TCP deployment agent: `DockerService` -> `TcpDeploymentClient` -> `DeploymentAgent` (port `4200`) -> `SystemProcessRunner`. The agent accepts only `docker compose` commands and binds `127.0.0.1`.

## Engineering constraints (always apply)

- Never hardcode credentials or secrets.
- Validate and constrain all user input (names, container ports, env keys/values, archive entries).
- Extract archives safely: reject absolute paths, `..`, symlinks/hardlinks, oversized files, excessive entry counts, and archives without a root-level `Dockerfile`.
- Handle Docker build/run failures explicitly with clear statuses and stored, truncated output.
- Implement clear error handling; do not swallow exceptions silently.
- Keep the design simple, modular, and maintainable. Explain important architectural decisions rather than generating unexplained code.
- Do not introduce Kubernetes, PostgreSQL, Next.js, Cloudflare Tunnel, or unnecessary infrastructure.
- Do not claim a feature works without testing it.

## Layout

```text
pom.xml
Dockerfile
compose.yaml
.dockerignore
get-docker.sh
mvnw, mvnw.cmd, .mvn/
src/main/java/com/example/shpaas/
  ShpaasApplication.java
  config/AppProperties.java
  config/DatabaseConfig.java
  config/DatabaseInitializer.java
  web/DeploymentController.java
  web/GlobalExceptionHandler.java
  dto/CreateDeploymentRequest.java
  domain/Deployment.java
  repo/DeploymentRepository.java
  agent/DeploymentAgent.java
  net/SocketProtocol.java
  service/ArchiveExtractor.java
  service/DockerService.java
  service/DeploymentService.java
  service/DeploymentPaths.java
  service/ComposeFileWriter.java
  service/EnvFileWriter.java
  service/ProcessRunner.java
  service/SystemProcessRunner.java
  service/TcpDeploymentClient.java
src/main/resources/templates/
src/main/resources/static/css/app.css
src/main/resources/application.properties
src/test/java/com/example/shpaas/
data/deployments/{uuid}/source/
data/deployments/{uuid}/compose.yml
data/paas.db
```

## Commands

```bash
./mvnw test                          # unit and integration tests
./mvnw package                       # build jar
mkdir -p /srv/shpaas/data            # host path shared with the control-plane container
SHPAAS_BIND_IP=192.168.56.10 SHPAAS_APP_DOMAIN=192.168.56.10.nip.io docker compose up -d --build
docker compose logs -f               # control-plane and Traefik logs
docker compose down                  # stop control plane (user deployments are separate projects)
```

Replace `192.168.56.10` with the VM's host-only adapter IP. Do not paste the literal `<vm-ip>`; bash treats it as a redirection.

Direct JVM run for debugging:

```bash
docker network create shpaas-proxy
./mvnw spring-boot:run
```

This uses `data/` for both Java and Docker paths and `localhost` as the app domain unless overridden.

JDK 17 is required for `./mvnw`; Maven is provided by the wrapper and the Compose image supplies its own JRE plus Docker CLI/Compose plugin. Docker Engine must be installed and reachable by the user running Compose (add the user to the `docker` group). UFW may remain inactive for this homework VM; do not expose the unauthenticated dashboard to a public network.

The control-plane container binds to `127.0.0.1` by default. Set `SHPAAS_BIND_IP` to the VM's host-only address to reach the dashboard from the host browser. Traefik listens on port 80 on the same bind address; `TRAEFIK_PORT` can override the host port.

## Deployment statuses

`building`, `running`, `stopped`, `build_failed`, `run_failed`, `missing`, `deleting`.

## Testing expectations

Unit tests cover validation, environment key/value rules, archive path-traversal rejection, exact `docker compose` argument construction, generated Traefik labels, and absence of host-port mappings. An integration test covers create → build → run → delete with a fake Docker process runner. Manual VM verification covers build → reachable app at `http://<name>.<domain>`, stop/start/restart, logs, env update via container recreate, delete/cleanup, and failure cases (bad archive, missing Dockerfile, failed build, failed start).
