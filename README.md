# Online Clipboard

A self-hostable online clipboard application for storing and sharing text and files across devices. Built with Spring Boot, Next.js, PostgreSQL, Redis, and S3-compatible object storage.

## Overview

Online Clipboard provides a centralized way to store clipboard content and access it across devices through a web interface.

The application uses a Spring Boot backend for business logic and API handling, a Next.js frontend, PostgreSQL for persistent storage, Redis for caching and shared state, and S3-compatible object storage for file handling.

The application is designed to support containerized deployment, multiple backend instances, and reverse-proxy-based traffic routing.

## Architecture

```mermaid
flowchart TD
    Client --> Caddy["Caddy Proxy"]
    Caddy --> Frontend["Static Frontend (Next.js)"]
    Caddy --> API["API Requests"]
    API --> LB["Backend Service (Load Balanced by Caddy reverse proxy)"]
    LB --> Backend1["Backend 1"]
    LB --> Backend2["Backend 2"]
    Backend1 --> PostgreSQL[("PostgreSQL")]
    Backend1 --> Redis[("Redis")]
    Backend1 --> S3["S3 Storage (MiniStack)"]
    Backend2 --> PostgreSQL
    Backend2 --> Redis
    Backend2 --> S3
```

### Architecture decisions

- **Stateless backend:** Multiple Spring Boot instances share the same infrastructure instead of maintaining instance-local application state.
- **Reverse proxy:** Caddy handles incoming traffic, serves static frontend assets, and routes API requests.
- **Shared database:** PostgreSQL provides persistent application storage.
- **Shared cache:** Redis provides centralized caching and shared state.
- **Object storage:** S3-compatible storage handles file uploads and storage independently of backend containers.
- **Containerization:** Docker Compose manages application services and their dependencies.

## Tech Stack

| Component | Technology |
| --- | --- |
| Frontend | Next.js, TypeScript |
| Backend | Java, Spring Boot |
| Database | PostgreSQL |
| Caching / Shared State | Redis |
| Object Storage | S3-compatible storage |
| Local S3 Environment | MiniStack |
| Reverse Proxy | Caddy |
| Containerization | Docker |
| Testing | Testcontainers |

## Running

From the project root:

```cmd
docker compose up -d --build --scale backend=2
```

This starts:
- Caddy
- Two Spring Boot backend instances
- PostgreSQL
- Redis
- MiniStack

## Deploying to AWS

Terraform and a GitHub Actions pipeline (ECR + ECS on EC2, RDS Postgres, ElastiCache Redis, S3 + CloudFront) live in [`terraform/`](./terraform/README.md). That README is the full runbook: apply, set one GitHub repository variable, push to `main`, and `terraform destroy` when done.

## Working

https://github.com/user-attachments/assets/b1239942-b196-452a-9dea-f9402d434c01

## Future Improvements

- Automated CI/CD using GitHub Actions.
- Production deployment on Azure or AWS.
- Monitoring and application metrics.
- Centralized logging.
- Automated database backups.
- Performance and load testing.
- Improved observability across backend instances.
