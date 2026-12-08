@FM-31 @US-13
Feature: User dashboard
  As an end user (Inês, Rui)
  I want to see my active trip with its running cost and my past trips and bookings with their breakdown
  So that I can keep track of my spending

  Background:
    Given a conventional station "Central" with capacity 10
    And an available "E_BIKE" "EB-01" at "Central" with battery 50%
    And Inês is logged in
    And Inês has a linked card ending in "4242" that the payment sandbox accepts

  Rule: The active trip shows its running cost (every started minute is billed)

    Scenario: A user without an active trip sees no running cost
      When Inês opens her dashboard
      Then Inês has no active trip on her dashboard

    Scenario Outline: The running cost of the active trip follows the clock
      Given Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      And the time is "<now>"
      When Inês opens her dashboard
      Then her active trip on "EB-01" shows <minutes> minutes, <overtime> overtime minutes and a running cost of <cost> €

      Examples:
        | now                  | minutes | overtime | cost  |
        | 2026-11-22T10:10:00Z | 10      | 0        | 2.50  |
        | 2026-11-22T10:10:01Z | 11      | 0        | 2.65  |
        | 2026-11-22T11:30:00Z | 90      | 0        | 14.50 |
        | 2026-11-22T11:30:01Z | 91      | 1        | 14.80 |

  Rule: Past trips show unlock fee, minutes, reservation fee, overtime, deposit and fines

    Scenario: A paid trip shows its full breakdown
      Given Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      And the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T10:20:00Z"
      When Inês opens her dashboard
      Then her past trip on "EB-01" shows:
        | unlockFee | minutes | reservationFee | overtimeMinutes | deposit | depositStatus | fines | total |
        | 1.00      | 20      | 0.00           | 0               | 10.00   | RELEASED      | 0.00  | 4.00  |
      And her past trip on "EB-01" is not highlighted as pending

    Scenario: A trip that fulfilled a reservation includes the reservation fee
      Given the time is "2026-11-22T09:55:00Z"
      And Inês reserved "EB-01"
      And the time is "2026-11-22T10:00:00Z"
      And Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      And the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T10:20:00Z"
      When Inês opens her dashboard
      Then her past trip on "EB-01" shows a reservation fee of 0.50 € and a total of 4.50 €
      And her past reservation on "EB-01" is "FULFILLED" with a fee of 0.50 €

  Rule: Pending payments are highlighted until they are settled (BR8, BR16, BR6)

    Scenario: A declined trip payment is highlighted with the amount still owed
      Given the payment sandbox declines the charges on Inês's card
      And Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      And the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T11:00:01Z"
      When Inês opens her dashboard
      Then her past trip on "EB-01" shows a deposit of 10.00 € "CAPTURED"
      And her past trip on "EB-01" is highlighted with 0.15 € pending

    Scenario: A settled payment is no longer highlighted
      Given the payment sandbox declines the charges on Inês's card
      And Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      And the telemetry reports the lock of "EB-01" closed at "Central" at "2026-11-22T11:00:01Z"
      And the payment sandbox accepts the charges on Inês's card again
      And Inês settles her pending payment
      When Inês opens her dashboard
      Then her past trip on "EB-01" is not highlighted as pending

    Scenario: The declined fee of an expired reservation is highlighted
      Given the payment sandbox declines the charges on Inês's card
      And the time is "2026-11-22T09:55:00Z"
      And Inês reserved "EB-01"
      And the time is "2026-11-22T10:11:00Z"
      And the reservation expiry check runs
      When Inês opens her dashboard
      Then her past reservation on "EB-01" is "EXPIRED" with a fee of 0.50 €
      And her past reservation on "EB-01" is highlighted with 0.50 € pending

  Rule: A user only sees their own trips and bookings

    Scenario: Another user's trips and reservations are not shown
      Given Inês unlocks "EB-01"
      And the telemetry reports the lock of "EB-01" open at "2026-11-22T10:00:00Z"
      When Rui opens his dashboard
      Then Rui has no active trip on his dashboard
      And Rui has no past trips and no past reservations