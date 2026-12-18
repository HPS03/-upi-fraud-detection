-- =============================================================================
-- V3: demo analyst accounts.
--
--   username  password     role
--   analyst   analyst123   ANALYST
--   admin     admin123     ADMIN
--
-- Passwords are stored as BCrypt hashes (cost 10), the same format Spring
-- Security's BCryptPasswordEncoder produces and verifies.
--
-- Demo only: committing credentials, even hashed, is not acceptable for a real
-- deployment. Production would create the first admin from a secret at
-- bootstrap time and force a password change on first login.
-- =============================================================================

INSERT INTO users (username, password_hash, full_name, role) VALUES
('analyst', '$2a$10$Pd.ekMkGg9wGA9UBz9dVVuAdEBfeOb5T3kVZACkU7To3vNBTqVffe', 'Demo Analyst', 'ANALYST'),
('admin',   '$2a$10$vZUItR99N1vmZT7sDu0IFeGYvLQFUMqib3GO7faLCl7UXb3NzcwSq', 'Demo Admin',   'ADMIN');
