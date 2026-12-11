@FM-30 @US-12
Feature: Full station and improper parking
  As a conventional user (Inês)
  I want to end my trip in the overflow zone when the station is full
  So that I am not fined

  Background:
    Given a conventional station "Riverside" with capacity 10
    And an available "E_BIKE" "EB-01" at "Riverside" with battery 80%
    And Inês is logged in
    And Inês has a linked card ending in "4242" that the payment sandbox accepts
    And Inês unlocks "EB-01"
    And the telemetry reports "EB-01" in use with battery 80% at "2026-11-22T10:00:00Z"

  Rule: The overflow zone is valid only when the station is at 100 % capacity (BR11)

    Scenario: With every dock taken the trip ends in the overflow zone without a fine
      Given a conventional station "Central" with capacity 20 and 20 docked e-bikes
      When the telemetry reports "EB-01" locked 8.0 m from "Central" at "2026-11-22T10:20:00Z"
      Then Inês's trip on "EB-01" ended in the overflow zone of "Central"
      And Inês is not fined for her trip on "EB-01"

    Scenario: With one free dock the overflow zone is refused and the parking is fined
      Given a conventional station "Central" with capacity 20 and 19 docked e-bikes
      When the telemetry reports "EB-01" locked 8.0 m from "Central" at "2026-11-22T10:20:00Z"
      Then Inês's trip on "EB-01" is "ACTIVE"
      And Inês is charged a fine of 20.00 € and a recovery cost of 10.00 € for her trip on "EB-01"

  Rule: The overflow zone has a 10 m radius, measured from the e-bike's telemetry (BR11)

    Scenario Outline: Ending in the overflow zone depends on the distance
      Given a conventional station "Central" with capacity 20 and 20 docked e-bikes
      When the telemetry reports "EB-01" locked <distance> m from "Central" at "2026-11-22T10:20:00Z"
      Then Inês's trip on "EB-01" is "<status>"

      Examples:
        | distance | status |
        | 10.0     | ENDED  |
        | 10.1     | ACTIVE |

  Rule: Locking outside a dock and outside a valid overflow zone is fined once per trip (BR10)

    Scenario: Improper parking is fined once and the trip keeps running until a dock
      Given a conventional station "Central" with capacity 20 and 5 docked e-bikes
      When the telemetry reports "EB-01" locked 50.0 m from "Central" at "2026-11-22T10:05:00Z"
      Then Inês's trip on "EB-01" is "ACTIVE"
      And Inês's active trip on "EB-01" shows a parking fine of 30.00 €
      When the telemetry reports "EB-01" in use with battery 80% at "2026-11-22T10:06:00Z"
      And the telemetry reports "EB-01" locked 60.0 m from "Central" at "2026-11-22T10:07:00Z"
      And the telemetry reports "EB-01" in use with battery 80% at "2026-11-22T10:08:00Z"
      And the telemetry reports "EB-01" locked 0.0 m from "Central" at "2026-11-22T10:10:00Z"
      Then Inês's trip on "EB-01" is "ENDED"
      And Inês is charged a fine of 20.00 € and a recovery cost of 10.00 € for her trip on "EB-01"
