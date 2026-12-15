@FM-39 @US-21
Feature: Damage liability
  As the operations manager (Sofia)
  I want confirmed damage assigned to the last user who did not report it
  So that the cost is recovered

  Background:
    Given a conventional station "Central" with capacity 10
    And an available "E_BIKE" "EB-01" at "Central" with battery 80%
    And an operator account "bruno@valeclaro.test"
    And Rui rode "EB-01" from "2026-12-01T09:00:00Z" to "2026-12-01T09:20:00Z"

  Rule: Damage reported by the next user at the start of their trip is assigned to the previous user (BR13)

    Scenario: The previous user is charged the repair and recovery cost and banned
      Given Inês started a trip on "EB-01" at "2026-12-01T10:00:00Z"
      And the time is "2026-12-01T10:05:00Z"
      And Inês reports damage on her trip
      And the ticket is assigned to "bruno@valeclaro.test"
      When "bruno@valeclaro.test" confirms the damage with a repair cost of 40.00 €
      Then the damage is assigned to Rui
      And Rui is charged 50.00 € for the damage
      And Rui's account is banned

    Scenario: Damage reported at the end of one's own trip is not assigned to the previous user
      Given Inês rode "EB-01" from "2026-12-01T10:00:00Z" to "2026-12-01T10:04:00Z"
      And the time is "2026-12-01T10:06:00Z"
      And Inês reports damage on her trip
      And the ticket is assigned to "bruno@valeclaro.test"
      When "bruno@valeclaro.test" confirms the damage with a repair cost of 40.00 €
      Then the damage confirmation is refused
      And Rui's account is not banned

  Rule: A banned account cannot log in or start new trips (BR13)

    Background:
      Given Rui was banned

    Scenario: A banned user cannot log in
      When Rui logs in with his password
      Then the login is refused because the account is banned

    Scenario: A banned user who is still logged in cannot start a trip
      When Rui unlocks "EB-01"
      Then the unlock is refused because the account is banned
