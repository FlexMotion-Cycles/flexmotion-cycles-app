@FM-24 @US-06
Feature: Reallocate bookings
  As a user with a booking (Helena)
  I want it moved to another vehicle when mine becomes unavailable
  So that the outing does not fail

  Rule: An accessible booking whose vehicle becomes unavailable moves to a vehicle of the same type at its pick-up hub, or is cancelled and refunded (BR23)

    Background:
      Given an accessible hub "Marginal" with step-free access and a technician from "09:00" to "18:00"
      And an accessible hub "City Park" with step-free access and a technician from "09:00" to "18:00"
      And an available "HANDBIKE" "HB-04" at "Marginal"
      And the support need "Pedals with the arms only" gives access to "HANDBIKE"
      And Helena is logged in with a linked card that the payment sandbox accepts
      And Sofia is logged in as an operator
      And the time is "2026-12-14T08:30:00Z"
      And Helena chooses "HB-04" on "2026-12-16" from "15:00" to "16:30" returning at "Marginal"
      And Helena booked it for "António Sousa" with the support needs "Pedals with the arms only"

    Scenario: Sofia removes a handbike with a booking for Wednesday (C6)
      Given an available "HANDBIKE" "HB-02" at "Marginal"
      When Sofia removes "HB-04"
      Then Helena's booking is "CONFIRMED" on "HB-02"
      And Helena's dashboard shows her booking moved from "HB-04" to "HB-02"

    Scenario: Every future booking of the removed vehicle is moved
      Given an available "HANDBIKE" "HB-02" at "Marginal"
      And Rui is logged in with a linked card that the payment sandbox accepts
      And Rui booked "HB-04" on "2026-12-17" from "10:00" to "11:30" returning at "Marginal"
      When Sofia removes "HB-04"
      Then Helena's booking is "CONFIRMED" on "HB-02"
      And Rui's booking is "CONFIRMED" on "HB-02"

    Scenario Outline: Every way a booked vehicle becomes unavailable
      Given an available "HANDBIKE" "HB-02" at "Marginal"
      When <event>
      Then Helena's booking is "CONFIRMED" on "HB-02"
      And "HB-04" is "<state>"

      Examples:
        | event                                                               | state       |
        | Sofia removes "HB-04"                                               | REMOVED     |
        | "HB-04" is taken out of service                                     | MAINTENANCE |
        | Sofia opened a ticket for "HB-04" at "2026-12-14T08:30:00Z"         | MAINTENANCE |
        | the telemetry reports the fault "BRAKE_FAILURE" on "HB-04"          | MAINTENANCE |
        | the telemetry reports "HB-04" locked at "Marginal" with battery 19% | MAINTENANCE |

    Scenario: Without another vehicle of the same type at the hub the booking is cancelled and refunded
      When Sofia removes "HB-04"
      Then Helena's booking is cancelled and refunded
      And the payment sandbox refunded the 5.00 € Helena paid
      And Helena's dashboard shows her booking cancelled and refunded

    Scenario: A vehicle of another type is never chosen
      Given an available "ADAPTED_TRICYCLE" "AT-01" at "Marginal"
      When Sofia removes "HB-04"
      Then Helena's booking is cancelled and refunded

    Scenario: A vehicle at another hub is never chosen
      Given an available "HANDBIKE" "HB-02" at "City Park"
      When Sofia removes "HB-04"
      Then Helena's booking is cancelled and refunded

    Scenario Outline: The replacement must be bookable (BR4)
      Given a "HANDBIKE" "HB-02" at "Marginal" in state "<state>" with battery <battery>% and <ticket> open ticket
      When Sofia removes "HB-04"
      Then Helena's booking is <result>

      Examples:
        | state       | battery | ticket | result                 |
        | AVAILABLE   | 20      | no     | "CONFIRMED" on "HB-02" |
        | AVAILABLE   | 19      | no     | cancelled and refunded |
        | AVAILABLE   | 80      | an     | cancelled and refunded |
        | MAINTENANCE | 80      | no     | cancelled and refunded |

    Scenario Outline: The replacement must not have an overlapping booking (BR21)
      Given an available "HANDBIKE" "HB-02" at "Marginal"
      And Rui is logged in with a linked card that the payment sandbox accepts
      And Rui booked "HB-02" on "2026-12-16" from "<start>" to "<end>" returning at "Marginal"
      When Sofia removes "HB-04"
      Then Helena's booking is <result>

      Examples:
        | start | end   | result                 |
        | 13:30 | 15:00 | "CONFIRMED" on "HB-02" |
        | 13:31 | 15:01 | cancelled and refunded |
        | 16:30 | 18:00 | "CONFIRMED" on "HB-02" |
        | 16:29 | 17:59 | cancelled and refunded |

    Scenario Outline: The most charged replacement is chosen, then the first by code
      Given a "HANDBIKE" "HB-03" at "Marginal" in state "AVAILABLE" with battery <hb03>% and no open ticket
      And a "HANDBIKE" "HB-02" at "Marginal" in state "AVAILABLE" with battery <hb02>% and no open ticket
      When Sofia removes "HB-04"
      Then Helena's booking is "CONFIRMED" on "<chosen>"

      Examples:
        | hb02 | hb03 | chosen |
        | 60   | 90   | HB-03  |
        | 90   | 60   | HB-02  |
        | 80   | 80   | HB-02  |

  Rule: A reservation whose e-bike becomes unavailable moves to an e-bike of the same type at the same station, or is cancelled without a fee (BR23, BR5, BR6)

    Background:
      Given a conventional station "Central" with capacity 10
      And an available "E_BIKE" "EB-01" at "Central" with battery 80%
      And Inês is logged in
      And Inês has a linked card ending in "4242" that the payment sandbox accepts
      And the time is "2026-12-14T08:45:00Z"
      And Inês reserved "EB-01"

    Scenario: A fault on the reserved e-bike moves the reservation to another e-bike
      Given an available "E_BIKE" "EB-02" at "Central" with battery 80%
      And the time is "2026-12-14T08:50:00Z"
      When the telemetry reports the fault "BRAKE_FAILURE" on "EB-01"
      Then her reservation is "ACTIVE" on "EB-02" until "2026-12-14T09:00:00Z"
      And "EB-02" is "RESERVED"
      And "EB-01" is "MAINTENANCE"
      And Inês's dashboard shows her reservation moved from "EB-01" to "EB-02"

    Scenario: Without another e-bike the reservation is cancelled and its fee is never charged
      Given an available "CARGO_E_BIKE" "CB-01" at "Central" with battery 80%
      And the time is "2026-12-14T08:50:00Z"
      When the telemetry reports "EB-01" locked at "Central" with battery 19%
      And the time is "2026-12-14T09:00:00Z"
      And the reservation expiry check runs
      Then her reservation is "CANCELLED"
      And "CB-01" is "AVAILABLE"
      And "EB-01" is "MAINTENANCE"
      And Inês is charged no reservation fee

    Scenario Outline: A reservation past its 15 minutes expires instead of moving (BR5)
      Given an available "E_BIKE" "EB-02" at "Central" with battery 80%
      And the time is "<time>"
      When the telemetry reports the fault "BRAKE_FAILURE" on "EB-01"
      Then her reservation is "<status>"

      Examples:
        | time                 | status  |
        | 2026-12-14T08:59:59Z | ACTIVE  |
        | 2026-12-14T09:00:00Z | EXPIRED |
