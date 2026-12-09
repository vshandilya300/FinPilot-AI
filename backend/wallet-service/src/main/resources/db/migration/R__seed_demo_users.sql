-- This repeatable migration is a no-op by default. The dev profile enables the
-- connection-local PostgreSQL setting so demo fixtures never appear elsewhere.
INSERT INTO users (id, email, full_name, password_hash, status)
SELECT id, email, full_name, password_hash, status
FROM (VALUES
    ('10000000-0000-4000-8000-000000000001'::UUID, 'alex@example.test', 'Alex Demo', '$2a$10$NZ84/cIh2RvuGE3ec8HTCOo4r3rwNcnj0zU7/yfMb7HqLzrYKonu6', 'ACTIVE'),
    ('10000000-0000-4000-8000-000000000002'::UUID, 'sam@example.test', 'Sam Demo', '$2a$10$6Bs6o7EkuufAalyF2fFKQOCO4w.cvRiWvMcRb/CA0Qfy6c3J3wjp6', 'ACTIVE'),
    ('10000000-0000-4000-8000-000000000003'::UUID, 'demo-reserve@finpilot.invalid', 'Demo Funding Reserve', '!', 'DISABLED'),
    ('10000000-0000-4000-8000-000000000004'::UUID, 'alex-transfer@example.test', 'Alex Transfer Demo', '$2a$10$NZ84/cIh2RvuGE3ec8HTCOo4r3rwNcnj0zU7/yfMb7HqLzrYKonu6', 'ACTIVE'),
    ('10000000-0000-4000-8000-000000000005'::UUID, 'sam-transfer@example.test', 'Sam Transfer Demo', '$2a$10$6Bs6o7EkuufAalyF2fFKQOCO4w.cvRiWvMcRb/CA0Qfy6c3J3wjp6', 'ACTIVE')
) AS demo_users(id, email, full_name, password_hash, status)
WHERE current_setting('finpilot.seed_demo_users', true) = 'on'
ON CONFLICT (email) DO NOTHING;
