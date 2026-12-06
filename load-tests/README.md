# Load tests (k6)

k6 load tests of the Service Level Objectives SLO1–SLO6 of the Product Specs report
(section 4.1), Jira task FM-793. They run against the Docker Compose stack with the fake
payment adapter, so they measure the platform and not the Stripe sandbox.

## Before a run

1. Make sure `.env` has the `LOADTEST_*` variables of `.env.example`
   (`LOADTEST_UID`/`LOADTEST_GID` must match `id -u` and `id -g`).
2. Start a **fresh** stack in the `loadtest` profile. Reservations and unlocks use up the
   seeded riders and e-bikes, so every run starts from an empty database:

   ```bash
   docker compose down -v
   SPRING_PROFILES_ACTIVE=loadtest docker compose up -d --build
   ```

   `docker compose down -v` deletes the database volume. Never run it on the demo instance;
   on the VM, use a separate stack for load tests.
3. Check that the backend seeded the data:

   ```bash
   docker compose logs backend | grep "Seeded"
   ```

## Run

```bash
docker compose --profile loadtest run --rm k6
```

## Test data (`loadtest` profile)

The backend seeds the data at start-up (`LoadTestDataSeeder`). Slot *n* is one rider and
one e-bike; the scripts derive the same codes:

| Data | Value |
|---|---|
| Stations | `LT Station 01`–`LT Station 20`, conventional, 30 docks each |
| E-bikes | `LT-0001`–`LT-0450`, AVAILABLE, 100 % battery (every 10th is a cargo e-bike) |
| Riders | `rider-0001@loadtest.flexmotion.test`–`rider-0450@…`, verified email, default sandbox card, password `LOADTEST_PASSWORD` |

## Results

Each run writes an HTML report to `load-tests/results/report.html` (ignored by Git).
