

# LeadFlow AI

*\*Multi-Agent Autonomous WhatsApp Sales Automation System\*\*

LeadFlow AI is an AI-driven sales automation platform designed to automate prospective-student admissions enquiries through WhatsApp.

The system uses a Spring Boot backend for business logic, a React dashboard for sales operations, MySQL for application data, Gemini for AI reasoning, Kipps.AI for WhatsApp communication, and n8n for workflow automation.

> \*\*Current development stage:\*\* Local project foundation (P1). Cloud deployment and live WhatsApp integration are not part of this phase.

---

## 1. Project Structure

```text

LeadFlow-AI/

│

├── backend/

│   ├── src/

│   │   ├── main/

│   │   │   ├── java/ai/leadflow/api/

│   │   │   │   └── health/

│   │   │   └── resources/

│   │   │       ├── application.properties

│   │   │       └── application-local.properties

│   │   └── test/

│   │       ├── java/ai/leadflow/api/

│   │       └── resources/

│   │           └── application-test.properties

│   ├── pom.xml

│   └── target/                 # Generated

│

├── frontend/

│   ├── src/

│   │   ├── lib/

│   │   │   └── api-client.ts

│   │   ├── App.tsx

│   │   ├── App.css

│   │   ├── index.css

│   │   └── main.tsx

│   ├── package.json

│   ├── package-lock.json

│   └── vite.config.ts

│

├── infra/

│   ├── docker-compose.yml
│   └── docker-compose.local.yml

│

├── docs/

│

├── .env.example

├── .gitignore

└── README.md

```

Backend automated tests currently reside in `backend/src/test/`.

---

## 2. Technology Stack

| Component | Technology |

|---|---|

| Backend | Java 21, Spring Boot 4.2.0 |

| Backend build | Maven 3.10.3 |

| ORM | Spring Data JPA, Hibernate |

| Production database | MySQL 8.4 |

| Test database | H2 2.5.252 |

| Frontend | React 19, TypeScript |

| Frontend tooling | Vite 8 |

| CSS | Tailwind CSS 4 |

| Workflow automation | n8n 3.6.2 |

| Containers | Docker, Docker Compose |

| Future AI integration | Google Gemini |

| Future WhatsApp integration | Kipps.AI |

### Tested local environment

- Windows 11

- Eclipse Temurin JDK 21.0.12.1

- Maven 3.10.3

- Node.js 24.20.0

- npm 11.19.0

- Docker 29.9.2

- Docker Compose 5.6.1

Frontend dependencies are resolved through the committed `package-lock.json`. Use `npm ci` for reproducible installation.

---

## 3. Prerequisites

Install the following before starting:

1\. JDK 21

2\. Apache Maven 3.10.x

3\. Node.js 24.x and npm

4\. Docker Desktop with Docker Compose

5\. Git

Ensure Docker Desktop is running before starting the containers.

---

## 4. First-Time Local Setup

Clone the repository:

```cmd

git clone <YOUR_GITHUB_REPOSITORY_URL>

cd LeadFlow-AI

```

Create the local environment file:

```cmd

copy .env.example .env

```

Open it:

```cmd

notepad .env

```

Replace every placeholder with your own generated secrets.

Requirements:

- MySQL passwords should be strong random values.

- `MYSQL_DATABASE` should be `leadflow`.

- `MYSQL_USER` should be `leadflow_app`.

- `N8N_ENCRYPTION_KEY` must be a persistent 64-character hexadecimal key (32 random bytes).

Never commit `.env` or share its contents.

Verify Compose configuration:

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml config --quiet

```

---

## 5. Start Local Infrastructure

Start MySQL and n8n:

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml up -d mysql n8n

```

Check container status:

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml ps

```

Follow container logs:

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml logs -f

```

### Local service addresses

| Service | Address |

|---|---|

| MySQL | localhost:3306 |

| n8n | http://localhost:5678 |

The base Compose file does not publish MySQL to the host. For local development with Spring Boot running on Windows, the local override binds MySQL to 127.0.0.1:3306. Include both Compose files in local commands. Do not use the local override in a deployed environment.

Complete the initial n8n owner setup in the browser.

For local development, n8n uses `http://localhost:5678/` for both its editor base URL and webhook URL. No public URL or cloud deployment is required in this phase.

### Persistent storage

Docker Compose creates two independent named volumes:

- `leadflow_mysql_data` — MySQL database files.

- `leadflow_n8n_rotated_data` — n8n configuration, workflows and SQLite database.

n8n uses its own storage. It does not share the LeadFlow application database.

Do not use `docker compose down -v` during normal development. It deletes named volumes and their stored data.

---

## 6. Start Spring Boot Backend

Open a new Windows CMD window.

Navigate to the project:

```cmd

cd LeadFlow-AI

```

Load the environment variables into this CMD session:

```cmd

for /f "usebackq tokens=1,* delims==" %A in (".env") do @set "%A=%B"

```

Verify that the required variables are loaded without printing their values:

```cmd

if defined MYSQL_PASSWORD (echo MYSQL_PASSWORD loaded) else (echo MYSQL_PASSWORD missing)

if defined MYSQL_USER (echo MYSQL_USER loaded) else (echo MYSQL_USER missing)

if defined MYSQL_DATABASE (echo MYSQL_DATABASE loaded) else (echo MYSQL_DATABASE missing)

```

Enter the backend directory:

```cmd

cd backend

```

Start using the local profile:

```cmd

mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local

```

The local profile connects Spring Boot to the MySQL container through localhost.

### Backend endpoints

| Endpoint | Purpose |

|---|---|

| `/api/v1/health` | Application health |

| `/api/v1/database` | Database connectivity |

| `/actuator/health` | Spring Boot Actuator health |

Test from another CMD window:

```cmd

curl.exe http://localhost:8080/api/v1/health

```

Expected:

```json

{

 "service": "leadflow-api",

 "status": "UP"

}

```

Test database connectivity:

```cmd

curl.exe http://localhost:8080/api/v1/database

```

Expected:

```json

{

 "status": "UP",

 "database": "leadflow"

}

```

---

## 7. Start React Frontend

Open another Windows CMD window.

Navigate to the frontend:

```cmd

cd LeadFlow-AI\frontend

```

Install dependencies on the first setup or after lockfile changes:

```cmd

npm.cmd ci

```

Start Vite:

```cmd

npm.cmd run dev

```

Open:

http://localhost:5173

The frontend communicates with Spring Boot through the Vite `/api` development proxy.

The frontend currently includes an application health dashboard and a reusable API client.

---

## 8. Configuration Profiles

Spring Boot uses separate configurations for development and automated tests.

### Local profile

Configuration:

`backend/src/main/resources/application-local.properties`

Database: MySQL 8.4.

Start:

```cmd

cd backend
mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local

```

### Test profile

Configuration:

`backend/src/test/resources/application-test.properties`

Database: isolated in-memory H2.

The application test explicitly activates the test profile using `@ActiveProfiles("test")`.

Run:

```cmd

cd backend

mvnw.cmd clean verify

```

The test profile must not connect to the local development MySQL database.

---

## 9. Build and Validation

### Backend tests

```cmd

cd backend

mvnw.cmd clean verify

```

### Frontend production build

```cmd

cd frontend

npm.cmd run build

```

### Frontend lint

```cmd

npm.cmd run lint

```

### Docker service status

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml ps

```

### n8n readiness

```cmd

curl.exe http://localhost:5678/healthz/readiness

```

Expected:

```json

{

 "status": "ok"

}

```

---

## 10. Stop Local Services

Stop Spring Boot and Vite using `Ctrl + C` in their respective terminal windows.

Stop Docker containers:

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml down

```

This stops and removes the containers but preserves their named volumes.

To start the containers again:

```cmd

docker compose --env-file .env -f infra\docker-compose.yml -f infra\docker-compose.local.yml up -d

```

---

## 11. Security Practices

- Actual credentials are stored in `.env`.

- `.env` is excluded through `.gitignore`.

- `.env.example` contains placeholders only.

- MySQL and n8n ports are bound to localhost for local development.

- n8n has a dedicated persistent encryption key.

- The n8n database is separate from LeadFlow MySQL.

- Automated tests use an isolated H2 database.

- Do not expose local development services publicly.

- Local HTTP and development cookie settings must be replaced with secure HTTPS configuration before deployment.

Never commit API keys, passwords, private documents or generated credentials.

---

## 12. Current Development Scope

P1 establishes the local development foundation.

Completed components include:

- Spring Boot health endpoint.

- React health dashboard.

- Vite-to-Spring Boot proxy.

- MySQL connectivity.

- H2-based test profile.

- n8n local container and persistent storage.

- Tailwind CSS integration.

- Reusable frontend API client.

Future phases will introduce:

- Core admissions domain models and database migrations.

- Lead and student management.

- Kipps.AI WhatsApp integration.

- Gemini-powered sales orchestration.

- Autonomous qualification and course recommendations.

- n8n automated follow-up workflows.

- Sales operations dashboard.

- Human escalation and reporting.

---

*\*LeadFlow AI — Local Development Foundation\*\*
