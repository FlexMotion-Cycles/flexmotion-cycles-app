# Load tests (k6)

k6 load tests of the Service Level Objectives of the Product Specs report (section 4.1),
Jira tasks FM-793 and FM-1559: SLO1–SLO7. The tests run against
the Docker Compose stack with the fake payment adapter, so they measure the platform and not
the Stripe sandbox.

## Before a run

1. Make sure `.env` has the `LOADTEST_*` variables of `.env.example`
   (`LOADTEST_UID`/`LOADTEST_GID` must match `id -u` and `id -g`).
2. Start a **fresh** stack in the `loadtest` profile: the backend seeds the data below and
   the fleet simulator simulates e-bikes `LT-0451`–`LT-0650` instead of its demo fleet.
   Reservations and unlocks use up the seeded riders and e-bikes, so every run starts from an
   empty database:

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

Keep `SPRING_PROFILES_ACTIVE=loadtest` in the shell: without it, Compose recreates the
backend with the profile of `.env`.

```bash
SPRING_PROFILES_ACTIVE=loadtest docker compose --profile loadtest run --rm k6
```

To run only some scenarios, list their keys:

```bash
SPRING_PROFILES_ACTIVE=loadtest SCENARIOS=slo3 docker compose --profile loadtest run --rm k6
```

## Scenarios

`load-tests.js` is the single entry point: each SLO is one file in `scenarios/`, shared code
is in `lib/`. The riders log in once, in `setup()`. The scenarios run one after the other,
10 s apart, so the load of one does not change the latencies of the next. k6 exits with a
non-zero code when a threshold fails.

| Key | SLO | File | Load | Threshold |
|---|---|---|---|---|
| `slo3` | SLO3 Station search is fast | `scenarios/slo3-stations.js` | 100 VUs for 1 min, 1 s think time | p95 of `GET /api/stations` < 300 ms, and every search answered 200 with stations |
| `slo1` | SLO1 Reserving a vehicle is fast | `scenarios/slo1-reserve.js` | 50 VUs × 4 reservations, 1 s think time | p95 of `POST /api/reservations` < 500 ms, and every reservation answered 201 |
| `slo2` | SLO2 Unlocking a vehicle is fast | `scenarios/slo2-unlock.js` | 50 VUs × 4 unlocks for immediate use, 1 s think time | p95 of `POST /api/trips` < 500 ms, and every unlock answered 202 |
| `slo5` | SLO5 No vehicle is reserved twice | `scenarios/slo5-double-reservation.js` | 50 VUs, one reservation each, all for the same e-bike at once | `double_reservation_created` = 1 and `double_reservation_conflicts` = 49 (409); `double_reservation_version_conflicts` shows how many lost the optimistic lock |
| `slo7` | SLO7 An unlock is confirmed promptly | `scenarios/slo7-unlock-confirmation.js` | 50 VUs, one unlock each at once, then `GET /api/trips/{id}` every 250 ms | p95 of `unlock_confirmation_time` (from `POST /api/trips` until the trip is ACTIVE) < 5 s; every unlock answered 202 and confirmed within 15 s (`unlock_confirmation_timeouts` = 0) |
| `slo4` | SLO4 Telemetry is processed promptly | `scenarios/slo4-telemetry-lag.js` | 200 simulated e-bikes, one reading each every 5 s (40/s); 1 VU reads the client indicators before and after 60 s | `telemetry_readings_per_second` ≥ 36 and `telemetry_mean_lag_seconds` < 5 (mean of the window); `telemetry_max_lag_seconds` (maximum of the day) is shown only |
| — | SLO6 The API is reliable | `lib/metrics.js` | every request of the run | `server_errors` (5xx, and timeouts after 10 s) < 1 % |

Scenarios that reserve or unlock use up their pool slots, so a second run needs a fresh
database (see *Before a run*):

| Scenario | Riders and e-bikes |
|---|---|
| `slo1` | slots 1–200: rider *n* reserves e-bike *n* |
| `slo2` | slots 201–400: rider *n* unlocks e-bike *n*; the trips stay waiting for the lock, as the simulator only knows e-bikes 451–650 |
| `slo5` | riders 401–450 all reserve e-bike 401 |
| `slo7` | slots 451–500: rider *n* unlocks e-bike *n*; the fleet simulator opens the lock and the trip becomes ACTIVE |
| `slo4` | slots 451–650 are simulated; 501–650 are used by no other scenario, so their telemetry never conflicts with a reservation or an unlock |

## Test data (`loadtest` profile)

The backend seeds the data at start-up (`LoadTestDataSeeder`). Slot *n* is one rider and
one e-bike; the scripts derive the same codes:

| Data | Value |
|---|---|
| Stations | `LT Station 01`–`LT Station 20`, conventional, 35 docks each |
| E-bikes | `LT-0001`–`LT-0650`, AVAILABLE, 100 % battery (every 10th is a cargo e-bike) |
| Riders | `rider-0001@loadtest.flexmotion.test`–`rider-0650@…`, verified email, default sandbox card, password `LOADTEST_PASSWORD` |
| Client manager | `client-manager@loadtest.flexmotion.test`, password `LOADTEST_PASSWORD` |
| Simulated e-bikes | `LT-0451`–`LT-0650` (`fleet-simulator/src/main/resources/application-loadtest.yml`), at the coordinates of their stations, so their locks really open |

## Results

Each run writes an HTML report to `load-tests/results/report.html` (ignored by Git).

## GitHub Actions

The workflow `.github/workflows/load-tests.yml` runs the load tests on a GitHub runner:

- **on demand**, from *Actions → Load tests (k6) → Run workflow*, on the chosen branch and
  with all scenarios or the keys given in *scenarios*;
- **every Monday at 22:00 UTC**, on `develop`, with all scenarios.

Each run starts a fresh stack in the `loadtest` profile, waits for the seeded data, runs k6
and keeps `report.html` as the `k6-report` artifact for 30 days; it fails when a threshold
fails. GitHub reads the workflow (button and schedule) from the default branch, so it is
active once it reaches `main`. It is not part of `ci.yml`, as a full run takes about 5 minutes.
