@FM-42 @US-24
Feature: Contract indicators
  As the client manager (Paulo)
  I want to see business and technical indicators for a chosen period
  So that I can check contract compliance and that the service handles demand

  Background:
    Given a fleet of 10 vehicles
    And service hours from 07:00 to 22:00

  Rule: Availability during service hours is checked against the 90 % SLA target

    Scenario Outline: Availability follows the SLA target boundary
      Given vehicles out of service for <hours> service hours in total on 2026-12-01
      When the client manager asks for the indicators from 2026-12-01 to 2026-12-01
      Then the availability is <availability> %
      And the availability SLA is <result>

      Examples:
        | hours | availability | result |
        | 15    | 90.00        | met    |
        | 16    | 89.33        | missed |

    Scenario: Time out of service outside service hours does not count
      Given a vehicle out of service from 2026-12-01 22:00 to 2026-12-02 07:00
      When the client manager asks for the indicators from 2026-12-01 to 2026-12-02
      Then the availability is 100.00 %

  Rule: Mean time to repair is checked against the 48 h SLA (BR24)

    Scenario Outline: Mean time to repair follows the SLA boundary
      Given a maintenance ticket closed <duration> after it opened on 2026-12-01
      When the client manager asks for the indicators from 2026-12-01 to 2026-12-03
      Then the mean time to repair SLA is <result>

      Examples:
        | duration    | result |
        | 48 h 00 min | met    |
        | 48 h 01 min | missed |

  Rule: Uses per day count the uses started in the period

    Scenario: Cancelled accessible bookings are not uses
      Given 4 trips started between 2026-12-01 and 2026-12-03
      And 3 accessible bookings starting between 2026-12-01 and 2026-12-03, 1 of them cancelled
      When the client manager asks for the indicators from 2026-12-01 to 2026-12-03
      Then the uses per day are 2.00

  Rule: Utilisation is the time in trips over the fleet's service time

    Scenario: Utilisation of one day
      Given trips lasting 15 hours in total during service hours on 2026-12-01
      When the client manager asks for the indicators from 2026-12-01 to 2026-12-01
      Then the utilisation is 10.00 %

  Rule: Technical indicators show API latency, error rate and telemetry lag

    Scenario: Telemetry lag of the readings processed in the period
      Given telemetry readings processed 1 second and 3 seconds after their timestamp on 2026-12-01
      When the client manager asks for the indicators from 2026-12-01 to 2026-12-01
      Then the mean telemetry lag is 2.0 seconds and the maximum is 3.0 seconds

  Rule: Only the client manager sees the indicators

    Scenario: An operator cannot see the contract indicators
      When an operator asks for the indicators from 2026-12-01 to 2026-12-01
      Then the request is forbidden
