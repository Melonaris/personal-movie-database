-- ---------------------------------------------------------------------------
-- V18: drop auth_session (plan.md -> Feature 3 "Login"). Since 2.0.0 the login
-- is the single sign-on's and the app keeps no sessions; the table stayed for
-- one version, so going back to 1.4.1 was possible. No other table refers to
-- it, and its index goes with it.
-- ---------------------------------------------------------------------------
DROP TABLE auth_session;
