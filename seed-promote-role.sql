-- seed-promote-role.sql
--
-- Registration via POST /api/v1/auth/register always creates a CUSTOMER —
-- there is deliberately no self-service way to become MANAGER/ADMIN (that
-- would be a privilege escalation hole). For demo purposes, promote an
-- already-registered user directly in the Auth Service database.
--
-- Usage:
--   1. Register a normal user via POST /api/v1/auth/register (e.g. manager@neobank.com)
--   2. Run this script against the auth-service MySQL container:
--
--      docker exec -i neobank-mysql-auth mysql -uroot -proot neobank_auth < seed-promote-role.sql
--
--   3. Log that user out and back in (or call /api/v1/auth/refresh) — the JWT
--      embeds the role at issuance time, so a stale token still says CUSTOMER
--      until a fresh token is generated.

UPDATE users SET role = 'MANAGER' WHERE email = 'manager@neobank.com';
UPDATE users SET role = 'ADMIN'   WHERE email = 'admin@neobank.com';

-- Verify:
SELECT email, role FROM users WHERE email IN ('manager@neobank.com', 'admin@neobank.com');
