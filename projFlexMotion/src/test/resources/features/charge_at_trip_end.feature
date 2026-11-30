@FM-33 @US-15
Feature: Charge at trip end
  As a conventional user (Inês)
  I want the trip total charged automatically when it ends, and to settle any failed payment myself
  So that I can keep riding

  Background:
    Given a conventional station "Central" with capacity 10
    And an available "E_BIKE" "EB-01" at "Central" with battery 50%
    And an available "E_BIKE" "EB-02" at "Central" with battery 50%
    And Inês is logged in
    And Inês has a linked card ending in "4242" that the payment sandbox accepts
    And Inês unlocks "EB-01"
    And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"

  Rule: The trip total is charged automatically when the trip ends (BR8)

    Scenario: An accepted payment pays the trip and releases the deposit
      When the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T10:20:00Z"
      Then Inês's trip on "EB-01" is paid with a charge of 4.00 €
      And the deposit of Inês's trip on "EB-01" is released
      And Inês has 0.00 € in pending payments

  Rule: A declined payment is covered by the 10.00 € deposit and only the remainder stays pending (BR8, BR16)

    Background:
      Given the payment sandbox declines the charges on Inês's card

    Scenario Outline: The deposit covers the amount due up to its value
      When the telemetry reports the lock of "EB-01" closed at "Central" at "<closedAt>"
      Then the deposit of Inês's trip on "EB-01" is captured for <captured> €
      And Inês has <pending> € in pending payments

      Examples:
        | closedAt             | captured | pending |
        | 2026-11-22T10:20:00Z | 4.00     | 0.00    |
        | 2026-11-22T11:00:00Z | 10.00    | 0.00    |
        | 2026-11-22T11:00:01Z | 10.00    | 0.15    |

  Rule: A pending payment refuses new trips and reservations until it is settled (BR8)

    Background:
      Given the payment sandbox declines the charges on Inês's card
      And the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T11:00:01Z"

    Scenario: A user with a pending payment cannot unlock
      When Inês unlocks "EB-02"
      Then the unlock is refused
      And no unlock command is sent for "EB-02"

    Scenario: A user with a pending payment cannot reserve
      When Inês reserves "EB-02"
      Then the reservation is refused
      And "EB-02" is still "AVAILABLE"

    Scenario: After settling the pending payment, new trips are allowed again
      Given the payment sandbox accepts the charges on Inês's card again
      When Inês settles her pending payment
      Then the settlement is accepted
      And Inês has 0.00 € in pending payments
      When Inês unlocks "EB-02"
      Then an unlock command is sent for "EB-02"

    Scenario: A declined settlement keeps the payment pending
      When Inês settles her pending payment
      Then the settlement is refused
      And Inês has 0.15 € in pending payments
      When Inês unlocks "EB-02"
      Then the unlock is refused
