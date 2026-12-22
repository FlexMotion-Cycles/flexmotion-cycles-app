# FlexMotion Cycles

[![CI FlexMotion Cycles](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/ci.yml)
[![Quality Gate (backend)](https://sonarcloud.io/api/project_badges/measure?project=FlexMotion-Cycles_flexmotion-cycles-app_backend&metric=alert_status)](https://sonarcloud.io/project/overview?id=FlexMotion-Cycles_flexmotion-cycles-app_backend)
[![Quality Gate (fleet simulator)](https://sonarcloud.io/api/project_badges/measure?project=FlexMotion-Cycles_flexmotion-cycles-app_fleet-simulator&metric=alert_status)](https://sonarcloud.io/project/overview?id=FlexMotion-Cycles_flexmotion-cycles-app_fleet-simulator)
[![Load tests (k6, weekly)](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/load-tests.yml/badge.svg?event=schedule)](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/load-tests.yml)
[![CD FlexMotion Cycles](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/cd.yml/badge.svg)](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/cd.yml)

## Project abstract

**FlexMotion Cycles** is an electric bike-share platform run as fleet-as-a-service for a city. A specialised operator runs the fleet under a contract with service levels, and the municipality sets the rules of use and follows the service through indicators.

One responsive web app and one account per user give access to two services:

- **Conventional**: e-bikes and cargo e-bikes at docked stations. The user unlocks one straight away or books it for 15 minutes, and pays for the time used.
- **Accessible**: wheelchair-bikes, handbikes and adapted tricycles at hubs with a technician. The user books a day and time at a fixed price, naming the passenger and their support needs.

A separate fleet simulator plays the part of the vehicles: it sends their telemetry (battery, position, lock and faults) to the platform over MQTT and receives the unlock commands.

**Concretization:** a municipal concession for the fictional city of Vale Claro, which combines short trips between stations with bookings with assistance (adapted fleet). All data is synthetic.

**Main technologies:** Java 21, Spring Boot 4, Thymeleaf, PostgreSQL 18, RabbitMQ 4.1 (MQTT), Stripe sandbox, Docker Compose and GitHub Actions.

## Project team

| Name | Role |
|------|------|
| David Saraiva Monteiro | Team Coordinator |
| Lucas Morgado dos Reis | Product Owner |
| Tomás Manuel Chaves Lopes | QA Engineer |
| Murilo Frezzato Francisco | DevOps Master |
| All | Developer |

## How to test

You need Docker with Docker Compose. The automated tests also need Java 21 and Maven.

### Try the application

From the repository root, start the full stack with the demo data:

```bash
cp .env.example .env    # only the first time: it overwrites an existing .env
SPRING_PROFILES_ACTIVE=demo docker compose up -d --build --wait
```

| What | Address |
|------|---------|
| Web app | http://localhost:8000 |
| API documentation (Swagger UI) | http://localhost:8000/swagger-ui.html |
| Backend health | http://localhost:8000/actuator/health |
| E-mails sent by the app (Mailpit) | http://localhost:8025 |

On an empty database, the `demo` profile creates stations, vehicles, one week of sample activity and one account per role. These accounts all use the password in `DEMO_PASSWORD` (file `.env`):

| Role | Account |
|------|---------|
| End user | `rider@demo.flexmotion.test` |
| Operator / hub technician | `operator@demo.flexmotion.test` |
| Client manager | `client@demo.flexmotion.test` |
| Admin | `admin@demo.flexmotion.test` |

Payments use a fake adapter by default, so no Stripe key is needed. `docker compose down` stops the stack and keeps the data; `docker compose down -v` also deletes it.

### Run the automated tests

Run each command from the repository root. The integration tests start their own containers with Testcontainers, so Docker must be running.

| Tests | Command |
|-------|---------|
| Backend: unit tests | `mvn -f projFlexMotion/pom.xml test` |
| Backend: unit, integration and Cucumber tests | `mvn -f projFlexMotion/pom.xml verify` |
| Fleet simulator: all tests | `mvn -f fleet-simulator/pom.xml verify` |
| End-to-end (Playwright and axe), with the backend tests | `mvn -f projFlexMotion/pom.xml verify -Pe2e` |
| Load tests (k6) | see [load-tests/README.md](load-tests/README.md) |

- Before the first end-to-end run, install the browser: `mvn -f projFlexMotion/pom.xml test-compile exec:java -Dexec.args="install chromium"`.
- The Stripe sandbox tests are skipped unless `STRIPE_SECRET_KEY` holds a Stripe test key.
- The JaCoCo coverage report is in `target/site/jacoco/index.html` of each project.

## Project bookmarks

| Resource | Link |
|----------|------|
| Deployed application | [deti-tqs-08.ua.pt:8000](http://deti-tqs-08.ua.pt:8000) (UA network or VPN) |
| API documentation | [Swagger UI](http://deti-tqs-08.ua.pt:8000/swagger-ui.html), [OpenAPI description](http://deti-tqs-08.ua.pt:8000/v3/api-docs) (UA network or VPN) |
| Source repository | [flexmotion-cycles-app](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app) |
| Related repositories | None: the backend, the web app and the fleet simulator are in this repository |
| Jira backlog | [Backlog](https://flexmotion-cycles.atlassian.net/jira/software/projects/FM/boards/1/backlog), [timeline](https://flexmotion-cycles.atlassian.net/jira/software/projects/FM/boards/1/timeline) |
| CI/CD pipelines | [CI](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/ci.yml), [CD](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/cd.yml), [load tests](https://github.com/FlexMotion-Cycles/flexmotion-cycles-app/actions/workflows/load-tests.yml) |
| Static analysis dashboard | [SonarQube Cloud](https://sonarcloud.io/organizations/flexmotion-cycles/projects) ([backend](https://sonarcloud.io/project/overview?id=FlexMotion-Cycles_flexmotion-cycles-app_backend), [fleet simulator](https://sonarcloud.io/project/overview?id=FlexMotion-Cycles_flexmotion-cycles-app_fleet-simulator)) |
| Observability dashboard | [Client back office](http://deti-tqs-08.ua.pt:8000/client) (client manager account): API latency, error rate and telemetry lag. [Backend health](http://deti-tqs-08.ua.pt:8000/actuator/health) (UA network or VPN) |
| Product specification report | [PDF](docs/TQS26-%20Product%20Specs%20report.pdf) |
| QA manual | [PDF](docs/TQS26-%20Quality%20Manual%20report.pdf) |
| User stories and acceptance criteria | [docs/user_stories.md](docs/user_stories.md) |
| Rules for AI assistants | [AGENTS.md](AGENTS.md) |
