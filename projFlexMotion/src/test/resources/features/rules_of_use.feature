@FM-41 @US-23
Feature: Rules of use
  As the client manager (Paulo)
  I want to set the maximum trip duration and each station's dock capacity and allowed vehicle types
  So that the service matches demand

  Rule: The maximum trip duration is between 15 and 240 minutes (BR18)

    Scenario Outline: The maximum trip duration follows the BR18 boundaries
      When the client manager sets the maximum trip duration to <minutes> minutes
      Then the change is <result>

      Examples:
        | minutes | result   |
        | 14      | refused  |
        | 15      | accepted |
        | 240     | accepted |
        | 241     | refused  |

    Scenario: Only the client manager changes the rules of use
      When an operator sets the maximum trip duration to 90 minutes
      Then the change is forbidden

  Rule: A capacity below the vehicles currently docked is refused (BR18)

    Scenario Outline: The dock capacity cannot go below the vehicles docked
      Given a conventional station "Town Hall Square" with 15 docks and 12 vehicles docked
      When the client manager sets the dock capacity of "Town Hall Square" to <docks>
      Then the change is <result>

      Examples:
        | docks | result   |
        | 11    | refused  |
        | 12    | accepted |
        | 20    | accepted |

  Rule: Changes apply only to trips started after the change (BR18)

    Background:
      Given a conventional station "Central" with capacity 10
      And an available "E_BIKE" "EB-01" at "Central" with battery 50%
      And Inês is logged in
      And Inês has a linked card ending in "4242" that the payment sandbox accepts
      And the maximum trip duration is 120 minutes

    Scenario: A trip started before the change keeps the previous maximum duration
      Given Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      When the client manager sets the maximum trip duration to 90 minutes at "2026-11-22T10:30:00Z"
      And the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T11:40:00Z"
      Then Inês sees a trip cost on "EB-01" of 16.00 € for 100 minutes with 0 overtime minutes

    Scenario: A trip started after the change uses the new maximum duration
      Given the client manager sets the maximum trip duration to 90 minutes at "2026-11-22T09:30:00Z"
      And Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      When the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T11:40:00Z"
      Then Inês sees a trip cost on "EB-01" of 17.50 € for 100 minutes with 10 overtime minutes

  Rule: Allowed vehicle types match the station's service (BR19)

    Scenario: A conventional station cannot allow accessible vehicles
      Given a conventional station "Town Hall Square" with 15 docks and 12 vehicles docked
      When the client manager allows only "WHEELCHAIR_BIKE" at "Town Hall Square"
      Then the change is refused
