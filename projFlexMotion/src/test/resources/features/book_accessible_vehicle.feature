@FM-34 @US-16
Feature: Find and book an accessible vehicle
  As an accessible-vehicle user (Rui, Helena)
  I want to choose an accessible vehicle and hub, book a day and time and pay the fixed price
  So that the vehicle and a technician are waiting for me

  Background:
    Given an accessible hub "Marginal" with step-free access and a technician from "09:00" to "18:00"
    And an accessible hub "City Park" with step-free access and a technician from "09:00" to "18:00"
    And an available "HANDBIKE" "HB-01" at "Marginal"
    And Rui is logged in with a linked card that the payment sandbox accepts
    And the time is "2026-12-09T20:00:00Z"

  Rule: Users filter accessible vehicles by type and see the hubs

    Scenario: Each accessible vehicle type says who it suits
      When Rui looks at the accessible vehicle types
      Then Rui sees these types, each with a description:
        | WHEELCHAIR_BIKE  |
        | HANDBIKE         |
        | ADAPTED_TRICYCLE |

    Scenario: Filtering by handbike shows the hubs with their access and technician hours
      Given an available "ADAPTED_TRICYCLE" "AT-01" at "City Park"
      When Rui looks for a "HANDBIKE"
      Then Rui sees "Marginal" with step-free access and a technician from "09:00" to "18:00"
      And "HB-01" is offered at "Marginal"
      And "AT-01" is not offered

  Rule: A booking starts and ends within the technician hours and lasts at most 90 minutes (BR20)

    Scenario: First handbike ride (C3)
      When Rui books "HB-01" on "2026-12-12" from "10:00" to "11:30" returning at "Marginal"
      Then his booking is "CONFIRMED" with a price of 5.00 €
      And Rui is charged 5.00 € for his booking

    Scenario Outline: Booking times at the limits
      When Rui books "HB-01" on "2026-12-12" from "<start>" to "<end>" returning at "Marginal"
      Then the booking is <result>

      Examples:
        | start | end   | result   |
        | 08:59 | 10:00 | refused  |
        | 09:00 | 10:00 | accepted |
        | 16:30 | 18:00 | accepted |
        | 16:31 | 18:01 | refused  |
        | 10:00 | 11:30 | accepted |
        | 10:00 | 11:31 | refused  |

  Rule: An accessible vehicle cannot have overlapping bookings (BR21)

    Scenario Outline: A second booking of the same vehicle
      Given Rui booked "HB-01" on "2026-12-12" from "10:00" to "11:30" returning at "Marginal"
      When Rui books "HB-01" on "2026-12-12" from "<start>" to "<end>" returning at "Marginal"
      Then the booking is <result>

      Examples:
        | start | end   | result   |
        | 11:30 | 13:00 | accepted |
        | 11:29 | 12:30 | refused  |

  Rule: The fixed price is paid in the payment sandbox and both stations are accessible

    Scenario: A declined payment creates no booking
      Given the payment sandbox declines the charges on Rui's card
      When Rui books "HB-01" on "2026-12-12" from "10:00" to "11:30" returning at "Marginal"
      Then the payment is declined
      And Rui has no accessible bookings

    Scenario: Saturday outing with a different return hub (C4)
      When Rui books "HB-01" on "2026-12-12" from "15:00" to "16:30" returning at "City Park"
      Then his booking is "CONFIRMED" with a price of 5.00 €

    Scenario: The return station must be accessible
      Given a conventional station "Central" with capacity 10
      When Rui books "HB-01" on "2026-12-12" from "10:00" to "11:30" returning at "Central"
      Then the booking is refused
