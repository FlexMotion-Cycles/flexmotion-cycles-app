@FM-36 @US-18
Feature: Hub operations
  As a hub technician (Bruno)
  I want to see today's bookings at my hubs and record the start and the return of each use
  So that the vehicles are ready and their state is always correct

  Background:
    Given an accessible hub "Riverside Hub" with step-free access and a technician from "09:00" to "18:00"
    And an accessible hub "Harbour Hub" with step-free access and a technician from "09:00" to "18:00"
    And an accessible hub "City Hub" with step-free access and a technician from "09:00" to "18:00"
    And the admin made "Bruno" a technician at "Riverside Hub"
    And the admin made "Bruno" a technician at "Harbour Hub"
    And Rui is logged in with a linked card that the payment sandbox accepts
    And the time is "2026-12-13T08:00:00Z"

  Rule: The agenda lists today's pick-ups and expected returns at all the technician's hubs, by time

    Scenario: Bruno sees today's pick-ups and returns at his hubs, with the battery and the support needs
      Given an available "HANDBIKE" "HB-01" at "Riverside Hub"
      And an available "WHEELCHAIR_BIKE" "WB-01" at "Harbour Hub"
      And an available "HANDBIKE" "HB-02" at "Riverside Hub"
      And an available "HANDBIKE" "HB-03" at "Riverside Hub"
      And an available "ADAPTED_TRICYCLE" "AT-01" at "City Hub"
      And Rui booked "HB-01" on "2026-12-14" from "10:00" to "11:00" returning at "Riverside Hub"
      And Rui booked "WB-01" on "2026-12-14" from "09:30" to "10:30" returning at "Harbour Hub"
      And Rui booked "HB-02" on "2026-12-15" from "10:00" to "11:00" returning at "Riverside Hub"
      And Rui booked "HB-03" on "2026-12-14" from "09:00" to "10:15" returning at "Riverside Hub"
      And Rui booked "AT-01" on "2026-12-14" from "09:30" to "10:30" returning at "City Hub"
      And the time is "2026-12-14T09:00:00Z"
      And Bruno recorded the start of the booking of "HB-03"
      When Bruno opens the hub agenda
      Then the agenda lists, in this order:
        | kind    | time  | vehicle |
        | PICK_UP | 09:30 | WB-01   |
        | PICK_UP | 10:00 | HB-01   |
        | RETURN  | 10:15 | HB-03   |
      And every entry shows the vehicle's battery and the passenger's support needs

  Rule: Only a technician of the pick-up hub starts a booking, and only on the booking's day

    Scenario Outline: Bruno starts the booking of "HB-01" on 14 December
      Given an available "HANDBIKE" "HB-01" at "<hub>"
      And Rui booked "HB-01" on "<day>" from "10:00" to "11:00" returning at "<hub>"
      And the time is "2026-12-14T09:45:00Z"
      When Bruno records the start of the booking of "HB-01"
      Then the start is <result>
      And "HB-01" is "<state>"

      Examples:
        | hub           | day        | result    | state     |
        | Riverside Hub | 2026-12-14 | accepted  | IN_USE    |
        | Riverside Hub | 2026-12-15 | refused   | AVAILABLE |
        | Riverside Hub | 2026-12-13 | refused   | AVAILABLE |
        | City Hub      | 2026-12-14 | forbidden | AVAILABLE |

  Rule: Only a technician of the return hub records the return, with its actual time and the vehicle's condition

    Background:
      Given an available "HANDBIKE" "HB-01" at "Riverside Hub"
      And Rui booked "HB-01" on "2026-12-14" from "10:00" to "11:00" returning at "Harbour Hub"
      And the time is "2026-12-14T10:00:00Z"
      And Bruno recorded the start of the booking of "HB-01"

    Scenario: A technician of the pick-up hub only cannot record the return
      Given the admin made "Marta" a technician at "Riverside Hub"
      And the time is "2026-12-14T11:00:00Z"
      When Marta records the return of the booking of "HB-01" in condition "OK"
      Then the return is forbidden
      And the booking of "HB-01" is "IN_PROGRESS"

    Scenario: A late return keeps its actual time
      Given the time is "2026-12-14T11:20:00Z"
      When Bruno records the return of the booking of "HB-01" in condition "OK"
      Then the return is accepted
      And the booking is completed, returned at "2026-12-14T11:20:00Z" and late
      And "HB-01" is "AVAILABLE"
      And "HB-01" is docked at "Harbour Hub"

    Scenario: A faulty vehicle goes to maintenance with a ticket
      Given the time is "2026-12-14T11:00:00Z"
      When Bruno records the return of the booking of "HB-01" as faulty with the note "Brake cable loose"
      Then the return is accepted
      And "HB-01" is "MAINTENANCE"
      And a staff ticket for "HB-01" is open with the deadline "2026-12-16T11:00:00Z" and the note "Brake cable loose"
      
  Rule: A vehicle that got a ticket or a battery-swap task while in use goes to maintenance when it is returned

    Scenario Outline: The technician finds nothing wrong, but the vehicle still needs maintenance
      Given an available "HANDBIKE" "HB-01" at "Riverside Hub"
      And Rui booked "HB-01" on "2026-12-14" from "10:00" to "11:00" returning at "Riverside Hub"
      And Rui booked "HB-01" on "2026-12-14" from "14:00" to "15:30" returning at "Riverside Hub"
      And an available "HANDBIKE" "HB-02" at "Riverside Hub"
      And the time is "2026-12-14T10:00:00Z"
      And Sofia is logged in as an operator
      And Bruno recorded the start of the booking of "HB-01" at "10:00"
      And <event>
      And "HB-01" is "IN_USE"
      And the time is "2026-12-14T11:00:00Z"
      When Bruno records the return of the booking of "HB-01" at "10:00" in condition "OK"
      Then the return is accepted
      And "HB-01" is "MAINTENANCE"
      And the booking of "HB-01" at "14:00" is "CONFIRMED" on "HB-02"

      Examples:
        | event                                                                    |
        | Sofia opened a ticket for "HB-01" at "2026-12-14T10:30:00Z"              |
        | the telemetry reports "HB-01" locked at "Riverside Hub" with battery 19% |

  Rule: A late return that reaches the next booking of the vehicle applies BR23

    Background:
      Given an available "HANDBIKE" "HB-01" at "Riverside Hub"
      And Rui booked "HB-01" on "2026-12-14" from "12:30" to "14:00" returning at "Riverside Hub"
      And Rui booked "HB-01" on "2026-12-14" from "14:00" to "15:30" returning at "Riverside Hub"
      And the time is "2026-12-14T12:30:00Z"
      And Bruno recorded the start of the booking of "HB-01" at "12:30"

    Scenario Outline: The next booking moves only when the return is after its start
      Given an available "HANDBIKE" "HB-02" at "Riverside Hub"
      And the time is "<returned>"
      When Bruno records the return of the booking of "HB-01" at "12:30" in condition "OK"
      Then the booking of "HB-01" at "14:00" is "CONFIRMED" on "<vehicle>"

      Examples:
        | returned             | vehicle |
        | 2026-12-14T14:00:00Z | HB-01   |
        | 2026-12-14T14:01:00Z | HB-02   |

    Scenario: Without another handbike at the hub the next booking is cancelled and refunded
      Given the time is "2026-12-14T14:01:00Z"
      When Bruno records the return of the booking of "HB-01" at "12:30" in condition "OK"
      Then the booking of "HB-01" at "14:00" is cancelled and its price is refunded