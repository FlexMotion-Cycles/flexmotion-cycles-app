@FM-35 @US-17
Feature: Support needs and access to the accessible fleet
  As a companion (Helena)
  I want to state who will use the vehicle and their support needs
  So that the technician can prepare
  And the client manager (Paulo) defines which support needs give access to each accessible vehicle type

  Background:
    Given an accessible hub "City Park" with step-free access and a technician from "09:00" to "18:00"
    And an accessible hub "Marginal" with step-free access and a technician from "09:00" to "18:00"
    And an available "WHEELCHAIR_BIKE" "WB-03" at "City Park"
    And the support need "Rides in their own wheelchair" gives access to "WHEELCHAIR_BIKE"
    And the support need "Needs extra balance to pedal" gives access to "ADAPTED_TRICYCLE"
    And Helena is logged in with a linked card that the payment sandbox accepts
    And the time is "2026-12-10T20:00:00Z"
    And Helena chooses "WB-03" on "2026-12-12" from "15:00" to "16:30" returning at "Marginal"

  Rule: A booking names the passenger and at least one support need (BR19)

    Scenario: Saturday outing with her father (C4)
      When Helena books it for "António Sousa", who uses a wheelchair, with the support needs "Rides in their own wheelchair" and the note "Little strength in his left arm"
      Then Helena's booking is "CONFIRMED" for "António Sousa"

    Scenario Outline: The passenger and the number of support needs
      When Helena books it for "<passenger>" with the support needs "<needs>"
      Then Helena's booking is <result>

      Examples:
        | passenger     | needs                         | result   |
        | António Sousa |                               | refused  |
        | António Sousa | Rides in their own wheelchair | accepted |
        |               | Rides in their own wheelchair | invalid  |

  Rule: Bookings without a support need that matches the vehicle type are refused

    Scenario Outline: Support needs against the vehicle type
      When Helena books it for "António Sousa" with the support needs "<needs>"
      Then Helena's booking is <result>

      Examples:
        | needs                                                       | result   |
        | Needs extra balance to pedal                                | refused  |
        | Rides in their own wheelchair                               | accepted |
        | Needs extra balance to pedal, Rides in their own wheelchair | accepted |

  Rule: The client manager defines which support needs give access to each accessible vehicle type

    Scenario Outline: A support need gives access to at least one accessible vehicle type
      When the client manager defines the support need "Help with the transfer" for the types "<types>"
      Then the support need change is <result>

      Examples:
        | types                      | result   |
        |                            | refused  |
        | HANDBIKE                   | accepted |
        | HANDBIKE, ADAPTED_TRICYCLE | accepted |
        | E_BIKE                     | refused  |

    Scenario: A change applies only to bookings made after it
      Given Helena booked it for "António Sousa" with the support needs "Rides in their own wheelchair"
      And the client manager lets "Rides in their own wheelchair" give access only to "HANDBIKE"
      When Helena books "WB-03" again on "2026-12-12" from "10:00" to "11:30" for "António Sousa" with the support needs "Rides in their own wheelchair"
      Then Helena's booking is refused
      And her first booking is still "CONFIRMED"

    Scenario: Only the client manager defines the support needs
      When an operator defines the support need "Help with the transfer" for the types "HANDBIKE"
      Then the support need change is forbidden

  Rule: Only the technicians of the booking's stations see the passenger and support needs

    Background:
      Given the admin made "Marta" a technician at "City Park"
      And the admin made "Bruno" a technician at "Marginal"
      And Helena booked it for "António Sousa", who uses a wheelchair, with the support needs "Rides in their own wheelchair" and the note "Little strength in his left arm"

    Scenario Outline: Who sees the passenger and support needs
      When <reader> opens Helena's booking as <role>
      Then the passenger data is <result>

      Examples:
        | reader | role           | result    |
        | Marta  | operator       | shown     |
        | Bruno  | operator       | shown     |
        | Sofia  | operator       | forbidden |
        | Paulo  | client manager | forbidden |

    Scenario: A technician removed from the hub no longer sees the passenger data
      Given the admin removed "Bruno" from the technicians at "Marginal"
      When Bruno opens Helena's booking as operator
      Then the passenger data is forbidden

    Scenario: Helena sees only the passenger's name
      When Helena opens her booking
      Then she sees the passenger "António Sousa"
      But she does not see the wheelchair use, the support needs or the note

    Scenario: Only operators can be technicians of a hub
      When the admin makes "Helena" a technician at "Marginal"
      Then the technician change is refused
