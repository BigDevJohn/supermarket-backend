# Refresh Token Design

## Goal

Add refresh-token support to the existing authentication API. Access JWTs last 15 minutes; refresh tokens last three days without use. A successful refresh rotates the refresh token and starts a new three-day inactivity window.

## Decisions

- Use opaque, cryptographically random refresh tokens rather than JWT refresh tokens.
- Persist only a one-way hash of each refresh token. Persist enough token history to identify reuse and revoke its token family.
- Allow one active refresh-token family per user. A new successful login revokes the previous family; simultaneous devices are not supported.
- Rotate the refresh token on every successful refresh. Reuse of a consumed, unexpired token revokes its family.
- Keep the existing access-token response field, `token`, for login and registration. The refresh token is sent only in an HttpOnly cookie.
- Logout revokes the refresh-token family. An already-issued access JWT remains valid until its 15-minute expiration; immediate access-token revocation is out of scope.

## API Contract

All endpoints are under `/supermarket/auth`.

### `POST /login`

- Preserve the current request and response JSON shape and status code.
- On successful authentication, return the access JWT in the existing `token` field and set the refresh-token cookie.
- Keep the existing login-failure contract unchanged.

### `POST /register`

- Preserve the current request, response JSON shape, and status code.
- After successful registration, return an access JWT in `token` and set a new refresh-token cookie.

### `POST /refresh`

- Requires no request body and no access-token `Authorization` header.
- Reads the refresh token from the cookie.
- On success, returns a newly issued access JWT in the existing `token` field and sets a newly rotated refresh-token cookie.
- Missing, unknown, expired, revoked, or otherwise invalid refresh tokens return HTTP 401 with a generic authentication error. The response must not disclose which validation failed and must clear the cookie.
- A submitted token already marked as consumed and still within its own three-day validity revokes its entire family and returns the same generic 401 response. An expired token is rejected with the same response but does not revoke a still-active family.

### `POST /logout`

- Requires no request body and no access-token `Authorization` header.
- Revokes the family identified by a recognized refresh cookie, if any.
- Is idempotent: always returns HTTP 204 and clears the cookie, including when it is absent or invalid.

The existing JWT authentication filter must bypass the auth endpoints, including the actual `/register` route, `/refresh`, and `/logout`, so an irrelevant or expired Bearer token does not prevent these operations.

## Token and Cookie Requirements

### Access token

- Continue issuing the existing signed JWT with the current issuer and subject conventions.
- Set expiration to 15 minutes from issuance, using UTC-based time handling.
- Keep the access token in the response JSON; clients continue to send it as a Bearer token to protected endpoints.

### Refresh token

- Generate a high-entropy, cryptographically random opaque value; it must not contain user-identifying data.
- Send its raw value only through the cookie. Do not place it in JSON, URLs, application logs, or database columns.
- Store a one-way hash of each issued token. Compare the hash of the presented value to the stored hash.
- Give each issued refresh token a three-day expiry from its issuance. On successful rotation, the replacement token and family inactivity expiry are set to three days after that refresh.
- Reject refresh after three days without successful use; the user must log in again. There is no separate absolute session lifetime while the user continues refreshing.

### Cookie

Use a cookie named `refresh_token` with:

- `HttpOnly`
- `Path=/supermarket/auth`
- `SameSite=Lax`
- `Max-Age=259200` seconds
- `Secure=true` in production and configurable for local HTTP development
- No `Domain` attribute

The cookie must also be cleared with matching path/security attributes on refresh failure and logout. Its max age must be renewed after each successful refresh. CORS must allow credentials only for explicitly configured origins; it must not use a wildcard origin with credentials.

Because cookies are sent automatically by browsers, refresh and logout must validate a supplied `Origin` against the configured frontend origin. Requests without an `Origin` header remain allowed for non-browser clients such as Postman. `SameSite` and CORS are supplementary controls, not substitutes for this origin check.

## Persistence and Lifecycle

Add Flyway migration(s) and persistence support for refresh-token families and issued tokens. The model must capture:

- Family/session identifier, owning user, creation time, sliding inactivity expiry, and revocation time/state.
- A unique hash for each issued refresh token, its family, issue time, individual expiry, and consumed/revoked state.
- An index for token-hash lookup and for family/user expiry and revocation operations.

Lifecycle:

1. After successful login, revoke any previous active family for the user and create a new family with its first token. Registration creates the initial family for the new user.
2. During refresh, validate the token hash, family state, and individual/family expiry. In one database transaction, mark the presented token consumed, extend the family expiry by three days, and persist the replacement token hash with its own three-day expiry.
3. If a consumed, unexpired token is presented again, revoke the family. Family-level updates and refresh operations must be serialized or locked so concurrent requests using the same token cannot both create valid successors.
4. Logout marks the recognized family revoked. It does not revoke already-issued access JWTs.
5. Run a daily cleanup that removes expired token records and expired/revoked families and their child records. Retain consumed-token hashes until their individual expiry so replay during the token's validity can revoke the family; expired tokens are always rejected even after their hashes are cleaned up.

The Flyway schema must remain compatible with the supported MySQL database. The test profile currently disables Flyway and relies on JPA schema generation; tests must still exercise the new entities and migration compatibility.

## Security Configuration

- Configure access and refresh lifetimes with defaults of 15 minutes and 3 days.
- Keep the refresh cookie's `Secure` behavior configurable by environment; production must use HTTPS and `Secure`.
- Preserve the configured frontend origin and credentialed CORS behavior without broadening allowed origins.
- Never log raw access or refresh token values.
- A refresh token is a credential: do not accept it in query parameters or request bodies.
- Return the same generic 401 shape for refresh failures. Continue using the repository's existing login error behavior.

## Testing and Acceptance Criteria

Automated tests must verify:

1. Access JWT expiry is 15 minutes and refresh cookie max age is three days.
2. Login and registration return the access token in `token` and set the refresh cookie.
3. A valid refresh returns a new access token, rotates the cookie, consumes the previous token, and extends the family expiry.
4. A family not refreshed for three days cannot be used; the client must log in again.
5. Reusing a consumed token revokes the family, and a new login invalidates the previously active family.
6. Logout revokes a recognized family, clears the cookie, and remains idempotent when the cookie is absent or invalid.
7. Missing, invalid, expired, and revoked refresh tokens return generic 401 responses and clear the cookie.
8. Concurrent refresh requests with the same token cannot both succeed in creating valid successor tokens.
9. Refresh and logout work without a Bearer token; a stale/invalid Bearer token does not block them.
10. Browser-origin validation and credentialed CORS behavior follow the configured origin policy.
11. The Flyway migration works with MySQL, and tests cover persistence using the configured test database.

Document a Postman smoke test using its cookie jar: log in, call a protected endpoint with the access token, call refresh with the stored cookie, verify the cookie changes, and call logout to verify it is cleared. After the access token expires, the refreshed token must authorize requests; after three days without refresh, the user must log in again.

## Out of Scope

- Multiple concurrent device/browser sessions per user.
- Immediate invalidation of access JWTs on logout or new login.
- Frontend implementation or token-storage changes.
- Password-reset, account-wide administrative revocation, and changes to existing login error semantics.
