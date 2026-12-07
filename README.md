# shpaas

A small self-hosted PaaS for deploying applications as Docker containers. It provides a server-rendered dashboard, builds uploaded archives or public GitHub repositories, and routes each app by hostname through Traefik.

This is a computer-networks homework MVP, not a production platform.

- Public dashboard: <https://deploy-cloud.kermitweb.me>
- Repository: <https://github.com/kermit504/self-hosted-paas>

> The dashboard has no authentication. Docker socket access is effectively root access. Do not expose this project to an untrusted public network.

## Features

- Deploy from a `.zip`, `.tar`, `.tar.gz`, or `.tgz` archive.
- Deploy from a public GitHub repository URL.
- Build and run each app as its own Docker Compose project.
- Route apps by hostname with Traefik; no per-app host port mappings.
- Start, stop, restart, view logs, update environment variables, and delete deployments.
- Background status reconciliation every 30 seconds.
- Safe archive extraction with path traversal, link, size, and entry-count checks.
- Custom TCP deployment agent between the control plane and Docker CLI.

## Architecture

```text
Browser
  |
  v
Traefik (port 80)
  |
  v
User app container on shpaas-proxy

Dashboard browser
  |
  v
Spring Boot control plane (port 8080)
  |
  v
DeploymentService -> DockerService -> TcpDeploymentClient
  |
  v
TCP 127.0.0.1:4200
  |
  v
DeploymentAgent -> SystemProcessRunner -> docker compose
  |
  v
Docker daemon through /var/run/docker.sock
```

The control plane and Traefik run in one Compose stack. Each user deployment runs as a separate Compose project and joins the external `shpaas-proxy` network. Traefik discovers user containers through Docker labels and routes `http://<name>.<app-domain>` to the app's internal container port.

The deployment agent is embedded in the control-plane JVM. It binds only to loopback and accepts only `docker compose` commands. Docker still uses `/var/run/docker.sock`; the custom TCP layer sits in front of the Docker CLI commands.

## Tech stack

- Java 17
- Maven
- Spring Boot 3.3.5
- Thymeleaf
- Spring JDBC with SQLite
- Docker Engine and Docker Compose
- Traefik v3.6
- Commons Compress

## Prerequisites

- Ubuntu VM or Linux host
- Docker Engine with the Compose plugin
- Java 17 for `./mvnw`
- At least 2 GB RAM; more is recommended for image builds
- A Docker network named `shpaas-proxy` for direct JVM runs
- Access to the Docker socket for the user running the control plane

## Quick start with Docker Compose

Build the control-plane jar first because the Dockerfile copies it into the image:

```bash
./mvnw package
mkdir -p /srv/shpaas/data
SHPAAS_BIND_IP=192.168.56.10 \
SHPAAS_APP_DOMAIN=192.168.56.10.nip.io \
docker compose up -d --build
```

Replace `192.168.56.10` with the VM's host-only adapter IP. Do not paste a literal `<vm-ip>`; bash treats it as a redirection.

Open the dashboard at `http://<SHPAAS_BIND_IP>:8080`.

Useful commands:

```bash
docker compose logs -f
docker compose down
docker compose up -d --build
```

`docker compose down` stops the control plane and Traefik. User deployments are separate Compose projects and are not removed by it.

## Direct JVM run

For local debugging:

```bash
docker network create shpaas-proxy
./mvnw spring-boot:run
```

This uses `data/` for both Java and Docker paths and the configured `shpaas.app-domain`. The dashboard listens on `127.0.0.1:8080` by default. Override the domain for local testing, for example `--shpaas.app-domain=localhost`.

## Configuration

The Compose stack uses these environment variables:

| Variable | Default | Purpose |
| --- | --- | --- |
| `SHPAAS_BIND_IP` | `127.0.0.1` | Host IP for the dashboard and Traefik bindings |
| `SHPAAS_PORT` | `8080` | Host port for the dashboard |
| `SHPAAS_TCP_PORT` | `4100` | Host port for the legacy TCP echo demo |
| `TRAEFIK_PORT` | `80` | Host port for Traefik |
| `SHPAAS_APP_DOMAIN` | `kermitweb.me` | Domain used for app hostnames |
| `SHPAAS_DASHBOARD_HOST` | `deploy-cloud.kermitweb.me` | Traefik host rule for the dashboard |

Application properties include:

| Property | Default | Purpose |
| --- | --- | --- |
| `server.address` | `127.0.0.1` | Dashboard bind address for a direct JVM run |
| `server.port` | `8080` | Dashboard HTTP port |
| `shpaas.data-dir` | `data` | Working data directory |
| `shpaas.host-data-dir` | `data` | Data path visible to the Docker daemon |
| `shpaas.app-domain` | `kermitweb.me` | Base domain for app URLs |
| `shpaas.agent-host` | `127.0.0.1` | Deployment agent bind host |
| `shpaas.agent-port` | `4200` | Deployment agent bind port |
| `shpaas.process-timeout` | `900s` | Docker command timeout |
| `shpaas.reconcile-interval-ms` | `30000` | Background status check interval |

The demo domain `kermitweb.me` uses Cloudflare-managed DNS. The Compose stack itself serves HTTP through Traefik; Cloudflare handles the public DNS side for the demo hostnames.

## Deploying an app

1. Create an archive with a **root-level `Dockerfile`**, or use a public GitHub repository with a root-level `Dockerfile`.
2. Open **New deployment** in the dashboard.
3. Enter a unique lowercase name and the app's internal container port.
4. Upload the archive or enter the GitHub URL.
5. Wait for the status to become `running`.
6. Open `http://<name>.<app-domain>`.

The container port is the port the application listens on **inside its container**. It is not the dashboard port, the agent port, or a host port.

Common values:

| App type | Container port |
| --- | --- |
| Static site on nginx | `80` |
| Node/Express | `3000` (if the app listens on 3000) |
| Spring Boot | `8080` (if unchanged) |
| Flask | `5000` (if unchanged) |
| Vite preview | `4173` |
| Python `http.server` | `8000` |

The generated Compose file has no `ports:` section. It uses a Traefik label instead:

```text
traefik.http.services.<container-name>.loadbalancer.server.port=<container-port>
```

If the port does not match the app's actual listen port, the container may start but Traefik will fail to reach it.

## Deployment lifecycle

Statuses used by the application:

- `building`
- `running`
- `stopped`
- `build_failed`
- `run_failed`
- `missing`
- `deleting`

Actions are implemented with `docker compose`:

| Action | Command |
| --- | --- |
| Build | `docker compose ... build app` |
| Run/start | `docker compose ... up -d app` |
| Stop | `docker compose ... stop app` |
| Restart | `docker compose ... up -d --force-recreate app` |
| Logs | `docker compose ... logs --tail 500 --timestamps app` |
| Status | `docker compose ... ps --format json app` |
| Delete | `docker compose ... down --rmi all --remove-orphans` |

## Data layout

```text
data/
  paas.db
  deployments/
    <uuid>/
      source/
      .env
      compose.yml
```

`paas.db` stores deployment metadata. The source tree, environment file, and generated Compose file live under `data/deployments/<uuid>/`.

Inside the control-plane container, the same data path is mounted at `/srv/shpaas/data` so build contexts written by Java are visible to the Docker daemon.

## Project structure

```text
src/main/java/com/example/shpaas/
  ShpaasApplication.java
  agent/DeploymentAgent.java
  config/AppProperties.java
  config/DatabaseConfig.java
  config/DatabaseInitializer.java
  domain/Deployment.java
  dto/CreateDeploymentRequest.java
  net/SocketProtocol.java
  repo/DeploymentRepository.java
  service/ArchiveExtractor.java
  service/ComposeFileWriter.java
  service/DeploymentService.java
  service/DockerService.java
  service/EnvFileWriter.java
  service/GitHubSourceFetcher.java
  service/SystemProcessRunner.java
  service/TcpDeploymentClient.java
  web/DeploymentController.java
  web/GlobalExceptionHandler.java
src/main/resources/
  application.properties
  static/css/app.css
  templates/
```

The TCP client and server are in:

- `service/TcpDeploymentClient.java`
- `agent/DeploymentAgent.java`

Shared framing helpers are in `net/SocketProtocol.java`.

## Testing

```bash
./mvnw test
```

Tests cover validation, environment key/value rules, archive path-traversal rejection, generated Compose arguments, Traefik labels, absence of host-port mappings, the TCP agent, and an end-to-end create/build/run/delete flow with a fake process runner.

## Security and limitations

- No authentication is implemented.
- Docker socket access is equivalent to root access.
- Bind the dashboard and Traefik to the VM or local network only.
- User apps do not publish host ports; only the dashboard and Traefik bind to the host.
- Only public GitHub repositories are supported.
- Builds run synchronously and can take a while on the first pull.
- The VM must stay powered on for deployed apps to remain reachable.
- This is a single-node MVP with no horizontal scaling or high availability.
- The generated user Compose file requires a root-level `Dockerfile`.
