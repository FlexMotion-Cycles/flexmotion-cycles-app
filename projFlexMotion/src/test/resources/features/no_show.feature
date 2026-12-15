@FM-37 @US-19
Feature: No-show
  As a hub technician (Bruno)
  I want to mark a booking as no-show
  So that the vehicle is released

  Background:
    Given an accessible hub "Riverside Hub" with step-free access and a technician from "09:00" to "18:00"
    And an accessible hub "City Hub" with step-free access and a technician from "09:00" to "18:00"
    And the admin made "Bruno" a technician at "Riverside Hub"
    And Rui is logged in with a linked card that the payment sandbox accepts
    And an available "HANDBIKE" "HB-01" at "Riverside Hub"
    And the time is "2026-12-13T08:00:00Z"
    And Rui booked "HB-01" on "2026-12-14" from "10:00" to "11:00" returning at "Riverside Hub"

  Rule: BR22 - a booking can be marked as no-show 30 minutes after its start

    Scenario Outline: Bruno marks the 10:00 booking as no-show at <time>
      Given the time is "<now>"
      When Bruno marks the booking of "HB-01" as no-show
      Then the no-show is <result>
      And the booking of "HB-01" is "<status>"

      Examples:
        | time     | now                  | result   | status    |
        | 10:29:59 | 2026-12-14T10:29:59Z | refused  | CONFIRMED |
        | 10:30:00 | 2026-12-14T10:30:00Z | accepted | NO_SHOW   |

  Rule: A no-show releases the vehicle and keeps the fixed price

    Scenario: The vehicle stays available at the hub and the price is not refunded
      Given the time is "2026-12-14T10:30:00Z"
      When Bruno marks the booking of "HB-01" as no-show
      Then the no-show is accepted
      And "HB-01" is "AVAILABLE"
      And "HB-01" is docked at "Riverside Hub"
      And the fixed price of the booking of "HB-01" is not refunded

    Scenario: The rest of the window can be booked again
      Given the time is "2026-12-14T10:30:00Z"
      And Bruno marked the booking of "HB-01" as no-show
      When Rui books "HB-01" on "2026-12-14" from "10:45" to "11:00" returning at "Riverside Hub"
      Then the booking is accepted

  Rule: Only a technician of the pick-up hub marks a no-show, and only before the start is recorded

    Scenario: A technician of another hub cannot mark the no-show
      Given the admin made "Marta" a technician at "City Hub"
      And the time is "2026-12-14T10:30:00Z"
      When Marta marks the booking of "HB-01" as no-show
      Then the no-show is forbidden
      And the booking of "HB-01" is "CONFIRMED"

    Scenario: A passenger who arrived late is not a no-show
      Given the time is "2026-12-14T10:10:00Z"
      And Bruno recorded the start of the booking of "HB-01"
      And the time is "2026-12-14T10:40:00Z"
      When Bruno marks the booking of "HB-01" as no-show
      Then the no-show is refused
      And the booking of "HB-01" is "IN_PROGRESS"