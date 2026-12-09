# Identity service authentication

## Implemented

- `POST /api/auth/register`: validates email, name, and password, normalizes email to lowercase, hashes the password with BCrypt, and returns only the public user fields. Duplicate email returns HTTP 409.
- `POST /api/auth/login`: checks active account status and BCrypt password hash; all invalid credentials return the same HTTP 401 response.
- JWT access tokens are signed with HS256, contain `iss`, `sub` (the user UUID), `iat`, `exp`, and `email` claims, and expire after 15 minutes by default.
- Identity-service runs on port 8080, disables sessions and CSRF for its stateless API, and leaves only registration, login, and health public. Other routes require a valid JWT.
- `JWT_SECRET` must be supplied through the environment and contain at least 32 UTF-8 bytes. A unique random development secret is stored in the ignored local `.env`.

## MVP database ownership

Identity-service reads and writes the `users` table created by wallet-service Flyway migrations. This keeps the current `wallets.user_id` foreign key valid while the project is small. Identity-service does not run migrations. Before independent production deployment, schema ownership and service boundaries need a migration plan; the wallet service should not gain write access to credentials.

## Security boundaries and limitations

Passwords are never returned by the API or stored in plaintext. Registration requires a 12-character minimum; the UTF-8 byte length is bounded to BCrypt's 72-byte limit. Tokens are bearer credentials, so transport must use TLS outside local development. Signing keys need rotation and managed-secret storage before deployment. There is no refresh-token flow, email verification, password reset, account lockout, rate limiting, or audit trail yet. Wallet-service validates the HS256 signature, configured issuer, and token timestamps, then uses only the signed `sub` user ID to find the caller's wallet and authorize the source side of transfers.

OpenAPI JSON is available at `GET /v3/api-docs`; Swagger UI is at `/swagger-ui.html`. Controller validation and request errors return RFC 9457 problem details.

## Tests

The test suite covers request validation and API responses, lowercase email normalization, BCrypt matching, duplicate registration and its race-safe unique constraint response, generic invalid-login handling, JWT claims/expiry, and tampered signature rejection.
