@FM-38 @US-20
Feature: Maintenance tickets
  As the operations manager (Sofia)
  I want tickets opened from user damage reports and by staff, with an SLA deadline,
  assigned to a workshop technician and closed after the repair
  So that the contract is met

  Background:
    Given a conventional station "Central" with capacity 10
    And an available "E_BIKE" "EB-01" at "Central" with battery 80%

  Rule: Damage can be reported up to 5 minutes after the trip (BR12, BR24)

    Scenario: A report 5 minutes after the trip ends opens a ticket with a 48-hour deadline
      Given Inês ended a trip on "EB-01" at "2026-11-30T10:30:00Z"
      And the time is "2026-11-30T10:35:00Z"
      When Inês reports damage on that trip
      Then a ticket for "EB-01" is open with deadline "2026-12-02T10:35:00Z"
      And "EB-01" is "MAINTENANCE"

    Scenario: A report 5 minutes and 1 second after the trip ends is refused
      Given Inês ended a trip on "EB-01" at "2026-11-30T10:30:00Z"
      And the time is "2026-11-30T10:35:01Z"
      When Inês reports damage on that trip
      Then the damage report is refused

    Scenario: A vehicle reported during the trip goes to maintenance when the trip ends
      Given Inês is logged in
      And Inês has a linked card ending in "4242" that the payment sandbox accepts
      And Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-30T10:00:00Z"
      And the time is "2026-11-30T10:05:00Z"
      When Inês reports damage on her current trip on "EB-01"
      Then a ticket for "EB-01" is open with deadline "2026-12-02T10:05:00Z"
      And "EB-01" is "IN_USE"
      When the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-30T10:20:00Z"
      Then Inês's trip on "EB-01" is "ENDED"
      And "EB-01" is "MAINTENANCE"

  Rule: Only the assigned technician closes the ticket, which releases the vehicle

    Background:
      Given an operator account "bruno@valeclaro.test"
      And Sofia opens a ticket for "EB-01" assigned to "bruno@valeclaro.test"

    Scenario: The assigned technician closes the ticket
      When "bruno@valeclaro.test" closes the ticket
      Then the ticket is closed
      And "EB-01" is "AVAILABLE"

    Scenario: Another operator cannot close the ticket
      Given an operator account "carla@valeclaro.test"
      When "carla@valeclaro.test" closes the ticket
      Then the close is refused
      And "EB-01" is "MAINTENANCE"
