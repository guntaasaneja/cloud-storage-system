# Cloud File Storage System ☁️

A distributed cloud-native file storage backend built with Spring Boot microservices.

## Architecture

```
Client -> API Gateway (Spring Cloud Gateway) -> Load Balancer -> Storage Node 1 / Storage Node 2
Client -> API Gateway (Spring Cloud Gateway) -> Metadata Service -> PostgreSQL
```

- **api-gateway** (`8080`) — single entry point, routes `/storage/**` to the load balancer and `/meta/**` to the metadata service.
- **load-balancer** (`8084`) — round-robins upload traffic across the storage nodes, fails over automatically if a node is down, and registers metadata for every stored file.
- **storage-node-1 / storage-node-2** (`8081` / `8082`, internal) — store file bytes to disk (`/app/data` in each container).
- **metadata-service** (`8083`, internal) — CRUD API for file metadata, backed by PostgreSQL.
- **postgres** (`5432`) — metadata database.

## Features
- API Gateway routing (Spring Cloud Gateway)
- Custom round-robin load balancer with automatic failover between storage nodes
- Multi-node distributed file storage
- Metadata management service with PostgreSQL persistence
- Multipart file upload and download
- Dockerized, one-command startup with Docker Compose
- Each service is independently runnable with Maven for local development

## Tech Stack
- Java 17
- Spring Boot 3.2 / Spring Cloud Gateway 2023.0.1
- Spring Data JPA + PostgreSQL
- Docker / Docker Compose
- Maven
- REST APIs

## Prerequisites
- Java 17
- Maven
- Docker and Docker Compose (for the containerized setup)

## Run with Docker Compose 

### 1. Start all services

From the project root:

```bash
docker compose up --build
```

This builds every Java service and starts Postgres, both storage nodes, the metadata service, the load balancer, and the API gateway.

### 2. Make a File 

Make a file in this home directory hello.txt having some text.

### 3. Test file upload

```bash
curl -i -F 'file=@hello.txt' http://localhost:8080/storage/upload
```

Expected response:

```http
HTTP/1.1 200 OK
Stored:hello.txt
```

The upload is also automatically registered in the metadata database.

### 4. Verify storage persistence on the host

```bash
ls -l storage-node-1/data
ls -l storage-node-2/data
```

Whichever node the load balancer picked will contain `test.txt`.

### 5. Inspect the metadata database

```bash
docker compose exec postgres psql -U postgres -d filestore -c '\dt'
docker compose exec postgres psql -U postgres -d filestore -c 'SELECT * FROM file_meta;'
```

### 6. Stop services

```bash
docker compose down
```

Add `-v` if you also want to drop the Postgres volume.

## Metadata API examples

### Create a metadata record directly

```bash
curl -i -X POST http://localhost:8080/meta \
  -H 'Content-Type: application/json' \
  -d '{
    "filename": "test.txt",
    "size": 5,
    "checksum": "abc123",
    "location": "storage-node-1:/app/data/test.txt"
  }'
```

### Read a metadata record

```bash
curl http://localhost:8080/meta/1
```

### List all metadata records

```bash
curl http://localhost:8080/meta
```

## Database Configuration

`metadata-service` connects to PostgreSQL using:

```text
jdbc:postgresql://<DB_HOST>:5432/filestore
username: postgres
password: pass
```

`DB_HOST` defaults to `localhost` for local runs and is set to `postgres` by Docker Compose.

## Notes
- Storage nodes are only reachable through the load balancer / API gateway; their ports are not published outside the Docker network.
- Uploaded files persist to the host folders `storage-node-1/data` and `storage-node-2/data` via bind mounts.
- The load balancer fails over to the other node automatically if one storage node is unreachable during upload.
- `mvn clean package -DskipTests` inside any service folder produces a runnable jar under `target/`.
