# AI-assisted code review — release PR `develop` → `main`

| Field | Value |
|---|---|
| Date | 2026-12-22 |
| Project | FlexMotion Cycles (TQS, UA) |
| Tool | Claude Code (desktop app), model Claude Opus 5.5 |
| Command | `/code-review high origin/develop` |
| Range reviewed | `origin/main...dd61ecc` (merge base with `main` → `develop` at `dd61ecc`) |
| Size | 99 files, +7269 / −225 lines, 24 commits (FM-1499 … FM-1505, PR #53 demo data) |
| Human accountable | _(name of the team member who decides each finding)_ |

## How the review was run

- The agent read the diff and the code it touches through `git` only (`git diff`, `git show`,
  `git grep`); the checkout was not changed and no files in the repository were edited.
- Two passes: a first pass over every hunk (correctness, removed behaviour, callers, AGENTS.md
  conventions) and a second pass over the hunks no finding touched.
- Policy (AGENTS.md section 10): AI review comments are suggestions only. A human decides
  each finding, applies any change by hand and is accountable for it.

## Findings

| # | Severity | File | Finding | Human decision (accepted / rejected / why) |
|---|---|---|---|---|
| 1 | Important | `projFlexMotion/src/main/resources/static/js/pages/fleet.js:112` (with `services/VehicleService.java`, `activate`) | The new fleet page shows "Put back in service" for any vehicle in MAINTENANCE without an open battery swap, even when it has an open maintenance ticket. `VehicleService.activate` only checks the battery swap, so a vehicle with an unrepaired fault becomes AVAILABLE and can be rented. Ticket close and battery-swap recording both refuse this state. |**Accepted.** The fix was applied by hand (see "Human decision" below). |

**Failure scenario (finding 1).** An operator opens a staff ticket on EB-1005, so it moves to
MAINTENANCE. The operator then clicks "Put back in service" on `/fleet`.
`PATCH /api/vehicles/{id}/activate` returns 200, and EB-1005 is listed as available while its
brake fault is still open. A rider unlocks it, and it goes back to MAINTENANCE only when the
trip ends.

**Suggested fix (finding 1).**
- Backend: `VehicleService` refuses MAINTENANCE → AVAILABLE while the vehicle has an open
  maintenance ticket (new `OpenMaintenanceTicketException`, HTTP 409).
- Page: the fleet page hides "Put back in service" for vehicles in `openTickets`.
- Tests: new unit and integration tests.

## Human decision

**Finding 1: accepted.**

I reviewed the finding and agree with it. A vehicle with an open maintenance ticket must not go
back to AVAILABLE from the fleet page. This matches the rule that closing a ticket
(`MaintenanceTicketService.close`) and recording a battery swap
(`BatterySwapTaskService.recordSwap`) already follow.

What was changed (applied by hand from the agent's proposal, not by the agent):

- `VehicleService` refuses MAINTENANCE → AVAILABLE, from `activate` and from `changeState`,
  while the vehicle has an open maintenance ticket. A new `OpenMaintenanceTicketException` is
  answered with HTTP 409 by `ApiExceptionHandler`. Removing the vehicle is still allowed.
- `fleet.js` hides "Put back in service" for vehicles with an open ticket and shows a
  "Ticket open" badge instead (text, not colour alone).
- Tests: three unit tests in `VehicleServiceTest` and one integration test in
  `VehicleControllerIT` (409 and the vehicle stays in MAINTENANCE), all with
  `@Requirement("FM-22")`.

Commit: `fix(fleet): keep a vehicle with an open ticket in maintenance [FM-22]`

| Decided by | Date |
|---|---|
| Lucas Morgado dos Reis | 2026-12-22 |

## Follow-up

| Item | Link / evidence |
|---|---|
| Fix branch | _(e.g. `fix/FM-<n>-block-activation-with-open-ticket`)_ |
| Fix PR into `develop` | _(link)_ |
| `mvn verify` result after the fix | _(paste the real result)_ |
| Release PR `develop` → `main` | _(link, CI and SonarCloud status)_ |
| CD run on `main` | _(link to the "CD FlexMotion Cycles" run)_ |

## Screenshots to attach

1. This review as shown in the Claude Code app.
2. The fix PR and the release PR with CI green and the SonarCloud quality gate passed.
3. The finished CD run in GitHub Actions.
