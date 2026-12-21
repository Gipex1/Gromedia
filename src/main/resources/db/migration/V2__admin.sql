INSERT INTO users (username, email, password_hash, role, created_at)
VALUES (
    'admin',
    'admin@example.com',
    '$2a$10$BekKysX.7nhCcoObuL1cHeee5DVJtpPiRIoIqK.pclSpqcO6sL4NK',
    'ROLE_ADMIN',
    now()
)
ON CONFLICT (username) DO NOTHING;