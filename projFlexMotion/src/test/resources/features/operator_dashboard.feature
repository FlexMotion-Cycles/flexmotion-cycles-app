@FM-23 @US-05
Feature: Operator dashboard
  As the operations manager (Sofia)
  I want one dashboard with the fleet status and the open tickets and tasks, with alerts on SLA risk
  So that I can decide rebalancing and priorities

  Background:
    Given Sofia is logged in as an operator
    And a conventional station "Town Hall Square" with capacity 3
    And a conventional station "Central Station" with capacity 10

  Rule: Vehicles by state and by station, with occupancy against capacity

    Scenario: The dashboard counts vehicles by state and the docks taken per station
      Given an available "E_BIKE" "EB-01" at "Town Hall Square" with battery 80%
      And an available "E_BIKE" "EB-02" at "Town Hall Square" with battery 80%
      And an available "E_BIKE" "EB-03" at "Town Hall Square" with battery 80%
      And an available "E_BIKE" "EB-04" at "Central Station" with battery 80%
      And "EB-03" is taken out of service
      When Sofia opens the operator dashboard
      Then the fleet has 3 "AVAILABLE" and 1 "MAINTENANCE" vehicles
      And "Town Hall Square" has 3 of 3 docks taken
      And "Central Station" has 1 of 10 docks taken

  Rule: Battery and position come from the latest telemetry

    Scenario: The newest reading is shown and a battery below 20% is flagged
      Given an available "E_BIKE" "EB-01" at "Central Station" with battery 80%
      And "EB-01" reports battery 21% at 40.6405, -8.6538 at "2026-12-07T08:00:00Z"
      And "EB-01" reports battery 19% at 40.6410, -8.6540 at "2026-12-07T08:05:00Z"
      When Sofia opens the operator dashboard
      Then "EB-01" shows battery 19% at 40.6410, -8.6540
      And "EB-01" is flagged as low battery

  Rule: Open tickets are sorted by deadline

    Scenario: The ticket due first comes first and closed tickets are not shown
      Given an available "E_BIKE" "EB-01" at "Central Station" with battery 80%
      And an available "E_BIKE" "EB-02" at "Central Station" with battery 80%
      And an available "E_BIKE" "EB-03" at "Central Station" with battery 80%
      And Sofia opened a ticket for "EB-01" at "2026-12-06T10:00:00Z"
      And Sofia opened a ticket for "EB-02" at "2026-12-05T10:00:00Z"
      And a closed ticket for "EB-03"
      When Sofia opens the operator dashboard
      Then the open tickets are "EB-02", "EB-01" in this order
      
  Rule: Open battery-swap tasks are shown, the oldest first

    Scenario: The vehicle waiting the longest comes first and recorded swaps are not shown
      Given an available "E_BIKE" "EB-01" at "Central Station" with battery 80%
      And an available "E_BIKE" "EB-02" at "Central Station" with battery 80%
      And an available "E_BIKE" "EB-03" at "Central Station" with battery 80%
      And the battery of "EB-02" drops to 19% at "2026-12-07T08:00:00Z"
      And the battery of "EB-01" drops to 15% at "2026-12-07T09:00:00Z"
      And the battery of "EB-03" drops to 10% at "2026-12-07T07:00:00Z"
      And Sofia recorded the battery swap of "EB-03"
      When Sofia opens the operator dashboard
      Then the open battery-swap tasks are "EB-02", "EB-01" in this order

  Rule: A ticket without a technician raises an alert 8 hours before its deadline (BR24)

    Background:
      Given an available "E_BIKE" "EB-01" at "Central Station" with battery 80%
      And Sofia opened a ticket for "EB-01" at "2026-12-05T16:25:00Z"

    Scenario: 8 h 01 min before the deadline there is no alert
      Given the time is "2026-12-07T08:24:00Z"
      When Sofia opens the operator dashboard
      Then the ticket for "EB-01" has no SLA alert

    Scenario: 8 h 00 min before the deadline there is an alert
      Given the time is "2026-12-07T08:25:00Z"
      When Sofia opens the operator dashboard
      Then the ticket for "EB-01" has an SLA alert

    Scenario: A ticket with a technician raises no alert
      Given the ticket for "EB-01" is assigned to "carlos@valeclaro.test"
      And the time is "2026-12-07T08:25:00Z"
      When Sofia opens the operator dashboard
      Then the ticket for "EB-01" has no SLA alert

  Rule: Only operators see the dashboard

    Scenario: An end user is refused
      When an end user opens the operator dashboard
      Then the request is refused with status 403