@FM-40 @US-22
Feature: Battery-swap tasks
  As the operations manager (Sofia)
  I want a battery-swap task created when a vehicle's battery drops below 20 %
  So that technicians like Bruno swap it in time

  Background:
    Given a conventional station "Central" with capacity 10
    And an available "E_BIKE" "EB-01" at "Central" with battery 80%

  Rule: 19 % = task created, 20 % = no task; at most one open task per vehicle (BR15)

    Scenario: A battery at 19 % opens a task and moves the vehicle to maintenance
      When the telemetry reports "EB-01" locked at "Central" with battery 19%
      Then "EB-01" has 1 open battery-swap task
      And "EB-01" is "MAINTENANCE"

    Scenario: A battery at 20 % opens no task
      When the telemetry reports "EB-01" locked at "Central" with battery 20%
      Then "EB-01" has 0 open battery-swap tasks
      And "EB-01" is "AVAILABLE"

    Scenario: A vehicle has at most one open task
      Given the telemetry reports "EB-01" locked at "Central" with battery 19%
      When the telemetry reports "EB-01" locked at "Central" with battery 15%
      Then "EB-01" has 1 open battery-swap task

  Rule: A vehicle in use moves to maintenance at the end of the trip

    Scenario: The battery drops below 20 % during a trip
      Given Inês is logged in
      And Inês has a linked card ending in "4242" that the payment sandbox accepts
      And Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      When the telemetry reports "EB-01" in use with battery 19% at "2026-11-22T10:10:00Z"
      Then "EB-01" has 1 open battery-swap task
      And "EB-01" is "IN_USE"
      When the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T10:20:00Z"
      Then Inês's trip on "EB-01" is "ENDED"
      And "EB-01" is "MAINTENANCE"

  Rule: The vehicle returns to available only after the swap is recorded

    Background:
      Given an operator account "bruno@valeclaro.test"
      And the telemetry reports "EB-01" locked at "Central" with battery 19%

    Scenario: Recording the swap makes the vehicle available again
      When "bruno@valeclaro.test" records the battery swap of "EB-01"
      Then "EB-01" has 0 open battery-swap tasks
      And "EB-01" is "AVAILABLE"

    Scenario: Closing a maintenance ticket does not release a vehicle waiting for a swap
      Given Sofia opens a ticket for "EB-01" assigned to "bruno@valeclaro.test"
      When "bruno@valeclaro.test" closes the ticket
      Then the ticket is closed
      And "EB-01" is "MAINTENANCE"
