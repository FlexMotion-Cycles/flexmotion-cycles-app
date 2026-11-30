@FM-19 @US-01
Feature: Sign up and log in
  As a new user (Inês)
  I want to create an account, confirm my email and log in
  So that I can reserve e-bikes and start trips

  Background:
    Given the time is "2026-11-30T10:00:00Z"

  Rule: Users under 18 on the registration date are refused (BR1)

    Scenario: A user who turns 18 today can sign up
      When Inês signs up born on "2008-11-30"
      Then her account is created with an unverified email
      And a confirmation email is sent to Inês

    Scenario: A user who turns 18 tomorrow is refused
      When Inês signs up born on "2008-12-01"
      Then the sign-up is refused
      And no confirmation email is sent

  Rule: The email is unique and the password has at least 8 characters

    Scenario: An email that already has an account is refused
      Given Inês signed up born on "1995-03-14"
      When Inês signs up born on "1995-03-14"
      Then the sign-up is refused because the email is already registered

    Scenario: A password with 7 characters is refused
      When Inês signs up with the password "1234567"
      Then the sign-up is refused

    Scenario: A password with 8 characters is accepted
      When Inês signs up with the password "12345678"
      Then her account is created with an unverified email

  Rule: An unverified email cannot reserve or start a trip, and the link works only once (BR2)

    Background:
      Given a conventional station "Central" with capacity 10
      And an available "E_BIKE" "EB-01" at "Central" with battery 80%
      And Inês signed up born on "1995-03-14"
      And Inês is logged in
      And Inês has a linked card ending in "4242" that the payment sandbox accepts

    Scenario: Before confirming her email Inês cannot reserve or unlock
      When Inês reserves "EB-01"
      Then the reservation is refused
      When Inês unlocks "EB-01"
      Then the unlock is refused
      And no unlock command is sent for "EB-01"

    Scenario: After confirming her email Inês can reserve
      Given Inês opens the confirmation link
      When Inês reserves "EB-01"
      Then her reservation is "ACTIVE" until "2026-11-30T10:15:00Z" with a fee of 0.50 €

    Scenario: The confirmation link works only once
      Given Inês opens the confirmation link
      When Inês opens the confirmation link
      Then the confirmation link is refused
      And her email is verified

  Rule: 3 failed logins in a row lock the account for 15 minutes (BR3)

    Background:
      Given Inês signed up born on "1995-03-14"

    Scenario: The third wrong password locks the account
      Given Inês entered a wrong password 2 times
      When Inês logs in with a wrong password
      Then the login is refused because the account is locked

    Scenario: The account is still locked at 14:59
      Given Inês entered a wrong password 3 times
      And the time is "2026-11-30T10:14:59Z"
      When Inês logs in with her password
      Then the login is refused because the account is locked

    Scenario: The account is unlocked at 15:00
      Given Inês entered a wrong password 3 times
      And the time is "2026-11-30T10:15:00Z"
      When Inês logs in with her password
      Then the login succeeds

    Scenario: A successful login resets the count of failed logins
      Given Inês entered a wrong password 2 times
      And Inês logs in with her password
      When Inês logs in with a wrong password
      Then the login is refused because the password is wrong