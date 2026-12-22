# AGENTS.md — FlexMotion Cycles

Instructions for AI assistants and agents working in this repository (practice AI2).
They must stay consistent with the QA Manual (`docs/TQS26- Quality Manual report.pdf`).
When a convention changes, the team updates this file in the same pull request.

## 1. Project context

FlexMotion Cycles is the TQS (Teste e Qualidade de Software, UA) group project: an electric
bike-share platform run as **fleet-as-a-service** for the fictional city of **Vale Claro**.
A specialised operator runs the fleet under an SLA; the municipality (client) sets the rules
and follows KPIs. Two services share one platform, one account per user, one telemetry feed:

- **Conventional**: e-bikes and cargo e-bikes at docked stations. Unlock now or book for
  15 min (fixed fee); pay-as-you-go (unlock fee + per-minute rate, deposit, overtime).
- **Accessible**: wheelchair-bikes, handbikes and adapted tricycles at hubs with a technician.
  Booked for a day/time, naming the passenger and at least one support need; fixed price.

Roles: end user, operator / field technician, client manager, platform admin.
Team: David Monteiro (Team Coordinator), Lucas Reis (Product Owner),
Tomás Lopes (QA Engineer), Murilo Francisco (DevOps Master). Everyone develops.

Sources of truth (read them before guessing):
- Business rules BR1–BR24, personas, scenarios, user stories US-01..US-24:
  `docs/TQS26- Product Specs report.pdf`. BR14 (geofencing) is out of the MVP; what was planned
  but not built is in its section 1.2 (Known limitations)
- Practices, policies, AI rules: `docs/TQS26- Quality Manual report.pdf`
- Course guidelines: `docs/guidelines/` · Diagrams: `docs/archicteture.png` (architecture),
  `docs/sequence_diagram.png`, `docs/umlflexmotion.jpeg` (domain model),
  `docs/bicycle_lifecycle.jpeg`
- Personas, user stories and acceptance criteria: `docs/user_stories.md`
- Backlog, epics, story keys, Xray tests: Jira project **FM**
  (https://flexmotion-cycles.atlassian.net/jira/software/projects/FM/boards/1/backlog).
  Agents have **no Jira access**: get Jira data from the human (Step 0, section 6).
  Never invent keys or acceptance criteria.

## 2. Architecture

**Layered monolith organised with ports and adapters (hexagonal).**

```
Web UI (Thymeleaf, responsive) ──HTTP──► REST API (controllers, JWT + role check)
                                              │ invoke
                                              ▼
                                   Services (business rules)
                                    │ ports (interfaces)   │ repositories
                                    ▼                      ▼
                     Adapters / Fakes              PostgreSQL (JPA)
        MQTT telemetry · Stripe sandbox · SMTP notifications
```

Rules every change must respect:
- **Controllers** (`boundary`) handle HTTP only: validation, mapping DTOs, status codes.
  No business logic; they call services.
- **Services** (`services`) hold all business rules (rental/booking, vehicle lifecycle,
  stations, users, maintenance tickets, pricing). They depend only on **ports** and
  repositories, never on a concrete external system.
- **Repositories** (`data`) are Spring Data JPA interfaces over PostgreSQL.
- **Domain** (`domain`) holds JPA entities. Entities are **never** exposed in the REST API:
  requests and responses use DTOs.
- **Ports** (`ports`): Telemetry (+ unlock commands), Payment (link card, hold, capture, charge,
  release, refund) and Notification (e-mail confirmation). Each port has a real adapter **and** a
  fake (`adapters`), chosen by `TELEMETRY_ADAPTER` (`mqtt`/`fake`), `PAYMENT_ADAPTER`
  (`stripe`/`fake`) and `NOTIFICATION_ADAPTER` (`smtp`/`fake`). The Geolocation (OpenStreetMap)
  and BicycleRack ports were planned but not built.
- Telemetry is event-driven: the fleet simulator (own container) publishes to RabbitMQ with
  the MQTT plugin; one `MqttTelemetryAdapter` subscribes and also publishes the unlock commands.
  The simulator must be replaceable by changing only the adapter.
- Every vehicle state change (from a user or from telemetry) runs in one transaction with
  **optimistic locking** on the vehicle and follows the lifecycle below.
- Time-dependent rules read time from an **injected `java.time.Clock`** (never `now()`
  directly), so boundaries such as 14:59 vs 15:00 are testable.
- Money uses `BigDecimal`. No card data is stored, only sandbox tokens. Support needs are
  health data: visible only to the technicians of the booking's stations. All data is synthetic.

Vehicle lifecycle (`docs/bicycle_lifecycle.jpeg`): `AVAILABLE → RESERVED | IN_USE |
MAINTENANCE | REMOVED`; `RESERVED → IN_USE | AVAILABLE`; `IN_USE → AVAILABLE`
(maintenance after the trip if needed); `MAINTENANCE → AVAILABLE | REMOVED`; `REMOVED` is final.
A vehicle leaves `MAINTENANCE` for `AVAILABLE` only with no open ticket and no open battery-swap
task. Invalid transitions are rejected.

Code layout:
- Backend: `projFlexMotion/` — Spring Boot 4, Java 21, Maven.
  Base package `pt.ua.tqs.flexmotion_cycles`, organised **by technical layer**
  (`boundary`, `dto`, `services`, `domain`, `data`, `ports`, `adapters`, `config`). The web UI is
  in `src/main/resources` (`templates`, `static`).
- Fleet simulator: `fleet-simulator/` — separate Spring Boot 4 service (US-07), Java 21,
  Maven. Base package `pt.ua.tqs.fleet_simulator`, same layering (`domain`, `services`,
  `ports`, `adapters`, `config`). It reaches the platform only through the MQTT broker.
- Load tests: `load-tests/` — k6 scenarios, one per SLO (instructions in `load-tests/README.md`).
- Infrastructure: `docker-compose.yml` (PostgreSQL 18, RabbitMQ 4.1 + MQTT, Mailpit, backend,
  fleet simulator, and k6 in the `loadtest` profile), variables in `.env.example`.
  Production: `docker-compose.prod.yml` (images from GHCR, database and broker ports closed),
  on the VM `deti-tqs-08.ua.pt` (self-hosted runner).
- Workflows (`.github/workflows/`): `ci.yml` (Compose stack check, tests, SonarQube Cloud quality
  gate, Xray import on `develop` and `main`, dependency review on pull requests), `cd.yml`
  (deploys `main`), `load-tests.yml` (k6, on demand and every Monday). Dependabot
  (`.github/dependabot.yml`) opens weekly update pull requests to `develop`.

## 3. Build, run and test commands

```bash
cp .env.example .env                 # once, from the repository root
docker compose up -d --build         # full stack; health: http://localhost:8000/actuator/health
cd projFlexMotion && mvn test        # unit tests (*Test, Surefire) + JaCoCo report
cd projFlexMotion && mvn verify      # unit + integration + Cucumber tests (*IT, Failsafe, Testcontainers)
cd projFlexMotion && mvn verify -Pe2e  # the above + browser tests (*E2E, Playwright + axe)
cd fleet-simulator && mvn verify     # fleet simulator: unit + integration + Cucumber tests + JaCoCo
```

Before the first `-Pe2e` run, install the browser in `projFlexMotion`:
`mvn exec:java -Dexec.args="install chromium"`. To run the load tests follow
`load-tests/README.md`: they need an empty database, so never run them on the demo instance.

Run the relevant tests before declaring any step finished and report the real result.

Deployment is never run by hand. After a green CI run on `main`, `cd.yml` builds the backend
and fleet simulator images, pushes them to GHCR tagged with the commit SHA, and the VM runner
pulls them and starts the stack with `docker compose up -d --no-build --wait`. The production
`.env` exists only on the VM (path in the `DEPLOY_ENV_FILE` repository variable) and never
enters the repository; volumes are never removed, so data survives deploys. The VM runs the
`demo` profile: on an empty database it seeds the demo stations, vehicles, sample activity and
one account per role, all with the password in `DEMO_PASSWORD`.

## 4. Language

Everything written in the repository is in **English**: code, identifiers, comments, Javadoc,
documentation, test names, Gherkin scenarios, commit messages and pull request text.
Conversation with the team may be in Portuguese; repository content may not.

## 5. Version control — forbidden for agents

- **Never** run git commands that change state: no `commit`, `push`, `pull`, `merge`,
  `rebase`, `checkout`/`switch`, `branch`, `stash`, `reset`, `tag`, `add`, etc.
- Never create pull requests, never merge, never deploy. Humans do all of it.
- The agent only **suggests** branch names and commit messages; the human runs them.
- Exception: the AI4 stories of section 10, where the agent commits, pushes the story branch
  and opens the pull request as described there.

## 6. Feature workflow (every implementation request starts here)

**Step 0 — Traceability (Jira + Xray).** Before writing any code, **ask the human** and wait
for the answers. Do not continue while any of these is missing:
- the Jira story key (`FM-<n>`) and the user story it maps to (`US-xx`);
- the epic the story belongs to;
- the Xray Tests already linked to the story (keys), if any;
- authorisation for the scope: which layers/files may be changed, whether new dependencies
  may be added, and whether commands such as `docker compose` or test runs may be executed.

Then:
1. Confirm the story against `docs/user_stories.md`; flag any difference to the human.
2. Restate the acceptance criteria and the business rules (BR*) it touches.
3. Review the Xray Tests the human listed (Gherkin scenarios / generic tests). If none
   exist, propose the Gherkin scenarios from the acceptance criteria. Xray Tests are not created
   by hand: CI creates them when it imports the results after the merge (section 7).
4. Suggest the branch name for the human to create (from Jira or the CLI):
   `<type>/FM-<n>-<short-kebab-description>`, e.g. `feat/FM-12-book-ebike`.
5. Propose a plan of small steps and wait for the human's OK.

**Small steps.** Implement one small, reviewable step at a time (one layer, one rule, or one
test set). Prefer test-first (TDD) for business rules.

**Propose first, apply after approval.** Never apply a step and show it afterwards. For each
step:
1. **Propose** it without touching any file: the Before and After of every file the step will
   change (format below), the tests that cover it and the commands that will be run.
2. **Wait** for the human's approval. If the human asks for changes, propose again.
3. **Apply** only what was approved, run the tests and report the real result together with
   the suggested commit message. Then stop before the next step.

**Show every code change with Before and After.** For each file the step changes show:

````markdown
**File:** `projFlexMotion/src/main/java/.../BicycleService.java`
**Before:**
```java
// existing code (or "new file")
```
**After:**
```java
// new code
```
**Why:** what changed, which rule/acceptance criterion it implements, and how it is tested.
````

**Suggest a commit message after every step** (Conventional Commits), with the Jira key so
the commit appears in the story's development panel:

```
<type>(<scope>): <imperative description> [FM-<n>]
```

Types: `feat`, `fix`, `test`, `refactor`, `docs`, `style`, `perf`, `build`, `ci`, `chore`.
Examples: `test(booking): add boundary tests for 15-minute expiry [FM-12]`,
`feat(booking): expire bookings after 15 minutes [FM-12]`.
The pull request title must also contain `FM-<n>`.

## 7. Testing rules

- **Unit tests** (`*Test`, JUnit 5 + Mockito, no Spring context for services and domain;
  controllers with `@WebMvcTest`): mandatory for every new or changed business rule in the
  service layer. Mock repositories and ports. Cover the exact boundaries from the BR tables
  (e.g. battery 19% refused / 20% accepted).
- **Integration tests** (`*IT`, Failsafe): repositories with Testcontainers (PostgreSQL),
  REST API with `@SpringBootTest` + REST Assured or MockMvc, telemetry adapter against the
  agreed message format on a RabbitMQ container, payment adapter against Stripe test mode
  (skipped without a test key in `STRIPE_SECRET_KEY`). Apart from the Stripe sandbox, tests
  never call external services.
- **Acceptance (BDD)**: every story has one feature file, tagged with its keys
  (`@FM-<n> @US-<nn>`), with at least one scenario per Jira acceptance criterion. Feature files
  live under `src/test/resources/features` and run with Cucumber (`CucumberIT`) in `mvn verify`.
- **End-to-end** (`*E2E`): Playwright for the main UI flows, one class per page, with axe-core
  checks (WCAG 2.1 AA); run with `-Pe2e`, not on every build.
- **Non-functional**: k6 load tests against SLO1–SLO7 of the Product Specs report.
- **Xray traceability**: every test of a story must be linked to it. Put `@Requirement("FM-<n>")`
  on **each test method** (the listener ignores it on the class); after the merge, link the
  Cucumber scenarios to the story once in Xray. Tests of a task without a user story carry no
  `@Requirement`. Do not rename test packages/methods casually: Xray auto-provisions tests by
  package + method name.
- Never weaken, skip or delete a failing test to make the build pass; report it.

## 8. Code style

- Java follows the **AOSP Java code style**. Constructor injection; no field `@Autowired`.
- Validate input with Bean Validation on DTOs; return proper HTTP status codes.
- **No hardcoded values.** Business constants (fees, limits, durations) are named constants
  or configuration, never magic numbers. Environment values (URLs, hosts, ports, topics,
  credentials) come from `application.properties` / environment variables, never from code.
- Keep comments short and useful; do not comment the obvious.
- Do not add dependencies without explaining why and asking the human first.

## 9. Definition of done (per story)

Acceptance criteria met · unit tests for every rule · integration tests where persistence,
API or adapters change · at least one Gherkin scenario per acceptance criterion · tests linked
in Xray · `mvn verify` passing locally before the PR · CI green and SonarQube quality gate
passing · PR approved by a team member other than the author · story accepted by the Product
Owner · documentation/API (OpenAPI) updated.

## 10. AI rules (course + team policy)

- A human is accountable for every change and must be able to explain it at a checkpoint.
  Never produce code the human cannot follow; explain instead of rushing.
- Agents never merge, release or deploy. AI review comments are suggestions only.
- Never send secrets, credentials or personal data to AI services; use synthetic data.
  Do not read or print `.env` values.
- Do not generate reports, evidence or test results without running/checking them.
- Planning and design decisions are made by the team: when in doubt, **ask**.

### Specification-driven generation (AI4)

Only these stories follow the course practice AI4 (an agent produces the change from its
Gherkin scenarios, with the acceptance criteria as input). Both are merged:

| Jira | User story | Feature file | Pull request |
|---|---|---|---|
| FM-40 | US-22 Battery-swap tasks | `battery_swap_tasks.feature` | #27 |
| FM-41 | US-23 Rules of use | `rules_of_use.feature` | #25 |

Every other story follows the feature workflow of section 6.

How an AI4 change reaches its pull request (agreed by the team):
1. Step 0 of section 6 still applies: story key, epic, linked Xray Tests and authorised scope.
2. The specification is the story's Gherkin feature file, written from the Jira acceptance
   criteria only. OpenSpec is not used. The agent may draft the feature file; a human reviews
   it before any code is generated. Xray Tests are not created by hand: CI creates them when it
   imports the results after the merge (section 7), and the Cucumber scenarios are then linked
   to the story once in Xray.
3. Story text without an acceptance criterion gets no scenario and no enforced rule; the agent
   asks the human how to handle it.
4. From the approved feature file the agent generates the whole change in one go (all
   authorised layers, step definitions, unit and integration tests), without the per-step
   Before/After approval of section 6. Sections 2, 7 and 8 still apply.
5. The human creates the story branch. The agent runs `mvn verify` and reports the real result.
   Only for these stories, and as an exception to section 5, the agent then commits on the
   story branch (Conventional Commits with the Jira key and a `Co-Authored-By` trailer naming
   the agent), pushes that branch and opens the pull request (title with `FM-<n>`, body stating
   that it was generated from the feature file). It never pushes to `develop` or `main`, never
   force-pushes, never approves and never merges.
6. Another team member reviews and approves the pull request and a human merges it. The team
   records in the QA Manual (section 6.4) the feature file, the pull request and what had to
   be corrected and why.