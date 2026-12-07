# Refresh Token Implementation Plan

> **For agentic workers:** This plan is for the user to execute manually in small steps and request review as needed. Do not implement without an explicit request. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add rotating, revocable refresh tokens with three-day inactivity expiry while preserving the existing access-token response contract and limiting access JWTs to 15 minutes.

**Architecture:** Keep access tokens as signed JWTs returned in the existing JSON `token` field. Create opaque random refresh tokens, return them only as HttpOnly cookies, and persist their hashes and family history so rotation, logout, and reuse detection can be enforced transactionally. Support one active family per user; a new login revokes the previous family.

**Tech Stack:** Java 21, Spring Boot, Spring Security, Spring Data JPA, Flyway, MySQL/H2, Auth0 `java-jwt`, JUnit 5, Mockito, Spring MockMvc.

---

## File Map

### Modify

- `src/main/java/jv/supermarket/auth/TokenService.java` — configure access JWT expiration to 15 minutes and use UTC-based `Instant`.
- `src/main/java/jv/supermarket/auth/AuthService.java` — include refresh-session creation, rotation, and revocation in auth use cases.
- `src/main/java/jv/supermarket/auth/AuthController.java` — expose refresh/logout endpoints and set/clear the refresh cookie without serializing its raw value.
- `src/main/java/jv/supermarket/security/filters/FilterTokenJWT.java` — bypass all public auth endpoints using their actual paths, including `/register`, `/refresh`, and `/logout`.
- `src/main/java/jv/supermarket/security/config/WebSecurityConfig.java` — retain public auth routes and configure credentialed CORS from an explicit origin property shared with the auth controller.
- `src/main/java/jv/supermarket/user/UserRepository.java` — add a user-row lock lookup used to serialize replacement of a user's single active family during login.
- `src/main/resources/application.properties` — define `api.security.access-token-ttl=PT15M`, `api.security.refresh-token-ttl=PT72H`, `api.security.refresh-cookie-secure=true`, and the explicit allowed origin.
- `src/main/resources/application-dev.properties` — set `api.security.refresh-cookie-secure=false` for local HTTP development and configure the local frontend origin.
- `src/main/resources/application-test.properties` — set `api.security.refresh-cookie-secure=false`, configure the test origin, and keep JPA-generated test schema working.
- `src/test/java/jv/supermarket/auth/AuthServiceTests.java` — update existing login/registration expectations for the internal auth result and refresh-session collaborator.
- `src/test/java/jv/supermarket/SupermarketApplicationTests.java` — add focused MockMvc coverage for end-to-end auth endpoints where it fits existing test conventions.
- `README.md` — document the Postman cookie-jar smoke test and the new login/refresh/logout behavior.

### Create

- `src/main/java/jv/supermarket/auth/AuthSessionResult.java` — internal result carrying access and refresh values from the service to the HTTP adapter; only access token is serialized.
- `src/main/java/jv/supermarket/auth/RefreshTokenFamily.java` — persistent user session with sliding expiry and revoked state.
- `src/main/java/jv/supermarket/auth/RefreshToken.java` — persistent token hash, family, individual expiry, and consumed state.
- `src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java` — family lookups and lock operations.
- `src/main/java/jv/supermarket/auth/RefreshTokenRepository.java` — unique token-hash lookup, lock lookup, and cleanup operations.
- `src/main/java/jv/supermarket/auth/RefreshTokenService.java` — secure token generation/hashing and transactional create/rotate/revoke lifecycle.
- `src/main/java/jv/supermarket/shared/customexception/InvalidRefreshTokenException.java` — expected invalid-refresh failure, distinct from the existing 400 login error.
- `src/main/java/jv/supermarket/config/AuthSchedulingConfig.java` — enable the daily refresh-token cleanup schedule.
- `src/main/resources/db/migration/V6__create_refresh_token_schema.sql` — MySQL-compatible family and token tables, constraints, and lookup indexes.
- `src/test/java/jv/supermarket/auth/TokenServiceTests.java` — verify the access token's 15-minute expiry.
- `src/test/java/jv/supermarket/auth/RefreshTokenRepositoryTests.java` — verify JPA family/token persistence and hash lookup.
- `src/test/java/jv/supermarket/auth/RefreshTokenServiceTests.java` — verify lifecycle, expiry, replay, and transaction-facing behavior.
- `src/test/java/jv/supermarket/auth/AuthControllerTests.java` — verify HTTP status, JSON shape, cookie flags, origin policy, and cookie clearing.

Keep the internal auth result and raw refresh value out of `AuthResponseDTO`; its public JSON shape remains `{"token":"..."}`.

## Task 1: Change and Verify Access JWT Lifetime

**Files:**
- Modify: `src/main/java/jv/supermarket/auth/TokenService.java`
- Modify: `src/main/resources/application.properties`
- Test: `src/test/java/jv/supermarket/auth/TokenServiceTests.java`

- [x] **Step 1: Add a failing expiration test**

Create `TokenServiceTests` using the test Spring context and active `test` profile. Generate a token for a persisted or in-memory `User`, decode it with `JWT.decode`, and assert its expiration is after the current instant and no later than 15 minutes after issuance. Keep a small time tolerance in the assertion rather than sleeping.

- [X] **Step 2: Run the focused test and confirm it fails**

Run: `.\mvnw.cmd -Dtest=TokenServiceTests test`

Expected: the test runs and fails because the current expiration is two hours.

- [x] **Step 3: Make the access lifetime configurable with the requested default**

Bind `api.security.access-token-ttl` as a `Duration`, defaulting to `PT15M`, and use `Instant.now().plus(accessTokenTtl)` for the JWT expiration. Preserve the existing issuer, subject, signing algorithm, and validation rules. Remove the hard-coded two-hour calculation and the non-UTC local-time conversion.

- [x] **Step 4: Run the focused test**

Run: `.\mvnw.cmd -Dtest=TokenServiceTests test`

Expected: PASS; decoded expiration is within the configured 15-minute window.

- [ ] **Step 5: Commit the access-token change**

```powershell
git add src/main/java/jv/supermarket/auth/TokenService.java src/main/resources/application.properties src/test/java/jv/supermarket/auth/TokenServiceTests.java
git commit -m "feat: limit access token lifetime"
```

## Task 2: Add Refresh-Token Persistence

**Files:**
- Create: `src/main/java/jv/supermarket/auth/RefreshTokenFamily.java`
- Create: `src/main/java/jv/supermarket/auth/RefreshToken.java`
- Create: `src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java`
- Create: `src/main/java/jv/supermarket/auth/RefreshTokenRepository.java`
- Create: `src/main/resources/db/migration/V6__create_refresh_token_schema.sql`
- Modify: `src/main/java/jv/supermarket/user/UserRepository.java`
- Test: `src/test/java/jv/supermarket/auth/RefreshTokenRepositoryTests.java`

- [ ] **Step 1: Write persistence tests for family and token records**

Add tests that persist a family owned by a user, persist a token hash associated with it, and query the token by its unique hash. Include constraints for unique token hashes and required family/user relationships.

- [ ] **Step 2: Run the focused persistence test and confirm it fails**

Run: `.\mvnw.cmd -Dtest=RefreshTokenRepositoryTests test`

Expected: compilation or test failure because the persistence types and repositories do not yet exist.

- [ ] **Step 3: Add the JPA entities and repositories**

Represent the family with its owner, creation time, sliding inactivity expiry, and revocation time. Represent each issued token with a unique hash, family, issue time, individual expiry, and consumed time. Add a repository query that can lock a token row while it is being rotated. Add a user-row lock query to serialize session replacement during login.

- [ ] **Step 4: Add the Flyway migration**

Create MySQL-compatible tables for families and tokens, with a foreign key to `users`, a unique constraint/index for the token hash, and indexes for user/family expiry and revocation queries. Keep naming and column types consistent with the existing migrations.

- [ ] **Step 5: Run the focused persistence test**

Run: `.\mvnw.cmd -Dtest=RefreshTokenRepositoryTests test`

Expected: PASS against the test profile's JPA-generated schema.

- [ ] **Step 6: Commit persistence**

```powershell
git add src/main/java/jv/supermarket/auth/RefreshTokenFamily.java src/main/java/jv/supermarket/auth/RefreshToken.java src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java src/main/java/jv/supermarket/auth/RefreshTokenRepository.java src/main/java/jv/supermarket/user/UserRepository.java src/main/resources/db/migration/V6__create_refresh_token_schema.sql src/test/java/jv/supermarket/auth/RefreshTokenRepositoryTests.java
git commit -m "feat: persist refresh token families"
```

## Task 3: Implement Refresh-Token Lifecycle

**Files:**
- Create: `src/main/java/jv/supermarket/auth/RefreshTokenService.java`
- Create: `src/main/java/jv/supermarket/shared/customexception/InvalidRefreshTokenException.java`
- Modify: `src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java`
- Modify: `src/main/java/jv/supermarket/auth/RefreshTokenRepository.java`
- Test: `src/test/java/jv/supermarket/auth/RefreshTokenServiceTests.java`

- [ ] **Step 1: Add failing service tests**

Cover these behaviors individually:

```text
createSession(user): creates a family and returns a high-entropy opaque token
rotate(validToken): consumes it, returns a different token, and extends family expiry by 3 days
rotate(expiredToken): rejects it
rotate(consumedUnexpiredToken): rejects it and revokes its family
revoke(validToken): revokes the family
createSession(userWithActiveFamily): revokes the old family before creating the replacement
rotate(sameTokenConcurrently): at most one successor is created; replay revokes the family
```

Use an injected/testable time source for expiry-boundary tests; do not use sleeps. Assert only hashes are persisted and review logging to ensure raw tokens are never emitted.

- [ ] **Step 2: Run the focused tests and confirm they fail**

Run: `.\mvnw.cmd -Dtest=RefreshTokenServiceTests test`

Expected: failures because the refresh lifecycle service is not implemented.

- [ ] **Step 3: Implement secure token creation and lookup**

Generate at least 256 bits using `SecureRandom`, encode as URL-safe Base64 without padding, and persist only a SHA-256 hash of the result. Use constant-time hash comparison if comparing in application code; prefer repository lookup by the unique hash. Never log the raw token.

- [ ] **Step 4: Implement transactional family lifecycle**

Make create/rotate/revoke operations transactional. Lock the user row when replacing a session and lock the matched token/family during rotation. A valid rotation consumes the presented token and stores the successor with an individual expiry of `now + 3 days`, while extending the family expiry to the same instant. Reuse of a consumed, unexpired token revokes the family; expired tokens are rejected without revoking a still-active family.

- [ ] **Step 5: Run lifecycle tests**

Run: `.\mvnw.cmd -Dtest=RefreshTokenServiceTests test`

Expected: PASS for creation, hashing, rotation, expiry, replay detection, revocation, session replacement, and concurrent-use behavior.

- [ ] **Step 6: Commit the lifecycle service**

```powershell
git add src/main/java/jv/supermarket/auth/RefreshTokenService.java src/main/java/jv/supermarket/shared/customexception/InvalidRefreshTokenException.java src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java src/main/java/jv/supermarket/auth/RefreshTokenRepository.java src/test/java/jv/supermarket/auth/RefreshTokenServiceTests.java
git commit -m "feat: rotate and revoke refresh tokens"
```

## Task 4: Connect Login, Registration, and Refresh Use Cases

**Files:**
- Create: `src/main/java/jv/supermarket/auth/AuthSessionResult.java`
- Modify: `src/main/java/jv/supermarket/auth/AuthService.java`
- Modify: `src/test/java/jv/supermarket/auth/AuthServiceTests.java`

- [ ] **Step 1: Update service tests first**

Keep the current successful/failed login and registration assertions. Add assertions that successful login and registration create a refresh session and return an internal result containing both access and refresh values. Add a refresh test that returns a newly generated access token after rotation.

- [ ] **Step 2: Run `AuthServiceTests` and confirm the new cases fail**

Run: `.\mvnw.cmd -Dtest=AuthServiceTests test`

Expected: the new tests fail because `AuthService` still returns only `AuthResponseDTO` and has no refresh-session dependency.

- [ ] **Step 3: Add the internal service result**

Create a result type with access and refresh values, used only between the service and controller:

```java
public record AuthSessionResult(String accessToken, String refreshToken) {
}
```

Do not use this type as a controller response body.

- [ ] **Step 4: Connect the auth use cases**

On successful login, generate the access JWT and create/retrieve the new refresh session after password verification. On successful registration, create the initial refresh session for the saved user. Add a refresh use case that rotates the supplied refresh token and generates a new access JWT for that token family’s user. Add logout delegation that revokes a recognized family and remains idempotent.

- [ ] **Step 5: Run the auth service tests**

Run: `.\mvnw.cmd -Dtest=AuthServiceTests test`

Expected: PASS; wrong-password behavior and existing registration behavior remain unchanged.

- [ ] **Step 6: Commit the auth use cases**

```powershell
git add src/main/java/jv/supermarket/auth/AuthSessionResult.java src/main/java/jv/supermarket/auth/AuthService.java src/test/java/jv/supermarket/auth/AuthServiceTests.java
git commit -m "feat: connect refresh sessions to auth flows"
```

## Task 5: Add Cookie-Based HTTP Endpoints

**Files:**
- Modify: `src/main/java/jv/supermarket/auth/AuthController.java`
- Modify: `src/main/resources/application.properties`
- Modify: `src/main/resources/application-dev.properties`
- Modify: `src/main/resources/application-test.properties`
- Test: `src/test/java/jv/supermarket/auth/AuthControllerTests.java`

- [ ] **Step 1: Add failing controller tests**

Using the repository's MockMvc conventions, assert:

- Login and registration return their existing statuses and JSON `token` field.
- Successful login, registration, and refresh set a `refresh_token` cookie.
- The cookie has `HttpOnly`, `Path=/supermarket/auth`, `SameSite=Lax`, and a 259200-second max age.
- Refresh returns 401 and a clearing cookie for missing, expired, unknown, revoked, and reused tokens.
- Logout returns 204 and clears the cookie when absent, invalid, or valid.
- Refresh/logout succeed without Bearer authorization.

- [ ] **Step 2: Run the focused controller tests and confirm they fail**

Run: `.\mvnw.cmd -Dtest=AuthControllerTests test`

Expected: failures because the routes and cookie behavior do not exist.

- [ ] **Step 3: Add response-cookie handling**

Use Spring `ResponseCookie` to create the cookie with the agreed attributes. Set its max age from `api.security.refresh-token-ttl`; set `Secure` from `api.security.refresh-cookie-secure`, defaulting to true and overridden to false only in local HTTP and test profiles. Set the allowed origin through `api.security.allowed-origin` and use the same property for CORS and the origin check. Do not expose `refreshToken` in the response DTO. Clear it by returning an empty cookie with `Max-Age=0` and the same path/security attributes.

- [ ] **Step 4: Add refresh and logout routes**

Add `POST /refresh` to read the cookie, call the auth service, return `AuthResponseDTO` with the access token, and rotate the cookie. Add `POST /logout` to revoke the recognized cookie value, always clear the cookie, and return 204. On an expected refresh-token exception, return the generic 401 `ApiError` and clear the cookie; do not catch unrelated exceptions.

- [ ] **Step 5: Add explicit origin validation for cookie endpoints**

Configure the frontend origin once and use it for both CORS and refresh/logout origin validation. Reject a supplied non-matching `Origin`; allow a missing `Origin` for Postman and other non-browser clients. Do not configure wildcard origins when credentials are enabled.

- [ ] **Step 6: Run the controller tests**

Run: `.\mvnw.cmd -Dtest=AuthControllerTests test`

Expected: PASS with unchanged JSON contracts and the specified cookie/error behavior.

- [ ] **Step 7: Commit the HTTP contract**

```powershell
git add src/main/java/jv/supermarket/auth/AuthController.java src/main/resources/application.properties src/main/resources/application-dev.properties src/main/resources/application-test.properties src/test/java/jv/supermarket/auth/AuthControllerTests.java
git commit -m "feat: expose refresh and logout endpoints"
```

## Task 6: Align Spring Security Filter Behavior

**Files:**
- Modify: `src/main/java/jv/supermarket/security/filters/FilterTokenJWT.java`
- Modify: `src/test/java/jv/supermarket/SupermarketApplicationTests.java`

- [ ] **Step 1: Add failing security integration tests**

Add MockMvc cases proving login, register, refresh, and logout are public auth routes; a stale/invalid Bearer token does not block refresh/logout; protected non-auth routes still require a valid access token.

- [ ] **Step 2: Run the focused application tests and confirm the auth-filter case fails**

Run: `.\mvnw.cmd -Dtest=SupermarketApplicationTests test`

Expected: at least the invalid-Bearer auth request fails under the current filter behavior.

- [ ] **Step 3: Correct the filter bypass paths**

Ensure `shouldNotFilter` excludes `/supermarket/auth/login`, `/register`, `/refresh`, and `/logout`. Replace the existing `/registrar` path check with the actual route. Do not bypass JWT validation for unrelated protected API routes.

- [ ] **Step 4: Run security integration tests**

Run: `.\mvnw.cmd -Dtest=SupermarketApplicationTests test`

Expected: PASS; auth routes ignore stale Bearer credentials while protected routes retain existing authorization.

- [ ] **Step 5: Commit security alignment**

```powershell
git add src/main/java/jv/supermarket/security/filters/FilterTokenJWT.java src/test/java/jv/supermarket/SupermarketApplicationTests.java
git commit -m "fix: align auth filter with refresh routes"
```

## Task 7: Expired-Record Cleanup and Schema Verification

**Files:**
- Create: `src/main/java/jv/supermarket/auth/RefreshTokenCleanupService.java`
- Create: `src/main/java/jv/supermarket/config/AuthSchedulingConfig.java`
- Modify: `src/main/java/jv/supermarket/auth/RefreshTokenRepository.java`
- Modify: `src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java`
- Test: `src/test/java/jv/supermarket/auth/RefreshTokenServiceTests.java`

- [ ] **Step 1: Add cleanup tests**

Verify that expired token history and expired/revoked families are removable, while consumed token history for a still-active family remains available until the token's own expiry.

- [ ] **Step 2: Run the focused cleanup test and confirm it fails**

Run: `.\mvnw.cmd -Dtest=RefreshTokenServiceTests test`

Expected: cleanup behavior is absent and the new assertion fails.

- [ ] **Step 3: Implement bounded daily cleanup**

Add indexed delete queries and a daily scheduled cleanup. Delete expired token records; delete expired or revoked families and their child records. Do not delete unexpired consumed-token hashes belonging to an active family.

- [ ] **Step 4: Verify the migration against MySQL**

Run the app/tests with a MySQL database configured through the existing `dev` profile and confirm Flyway applies `V6__create_refresh_token_schema.sql`. Do not copy database credentials into source or commit them. The standard test profile has Flyway disabled, so H2 entity tests alone do not prove migration compatibility.

- [ ] **Step 5: Run the focused tests and commit**

Run: `.\mvnw.cmd -Dtest=RefreshTokenServiceTests test`

Expected: PASS; active replay history remains while expired/revoked data is cleaned.

```powershell
git add src/main/java/jv/supermarket/auth/RefreshTokenCleanupService.java src/main/java/jv/supermarket/config/AuthSchedulingConfig.java src/main/java/jv/supermarket/auth/RefreshTokenRepository.java src/main/java/jv/supermarket/auth/RefreshTokenFamilyRepository.java src/test/java/jv/supermarket/auth/RefreshTokenServiceTests.java
git commit -m "chore: clean expired refresh token records"
```

## Task 8: Document and Run the Full Acceptance Suite

**Files:**
- Modify: `README.md`
- Test: `src/test/java/jv/supermarket/auth/TokenServiceTests.java`
- Test: `src/test/java/jv/supermarket/auth/RefreshTokenServiceTests.java`
- Test: `src/test/java/jv/supermarket/auth/AuthControllerTests.java`
- Test: `src/test/java/jv/supermarket/SupermarketApplicationTests.java`

- [ ] **Step 1: Add the Postman smoke-test instructions**

Document: log in and retain the cookie jar; use the JSON access token on a protected route; call refresh without a body or Bearer header; verify the cookie changes and the returned access token works; call logout and verify the cookie is removed. State that three days without refresh requires a new login.

- [ ] **Step 2: Run focused auth tests together**

Run: `.\mvnw.cmd -Dtest=TokenServiceTests,RefreshTokenServiceTests,AuthServiceTests,AuthControllerTests,SupermarketApplicationTests test`

Expected: PASS for expiry, persistence, rotation, replay, logout, cookie, origin, and security behavior.

- [ ] **Step 3: Run the full suite**

Run: `.\mvnw.cmd test`

Expected: BUILD SUCCESS with existing product, order, stock, audit, and authentication tests passing.

- [ ] **Step 4: Review final diff and commit documentation**

Run:

```powershell
git diff --check
git status --short
```

Expected: no whitespace errors and only intended refresh-token files changed.

```powershell
git add README.md
git commit -m "docs: describe refresh token usage"
```

## Spec Coverage Checklist

- Access JWT expires after 15 minutes: Task 1.
- Refresh token is random, opaque, hashed at rest, and cookie-only: Tasks 2–5.
- Three-day inactivity expiry and rotation: Tasks 1, 3, and 5.
- Reuse revokes family, including serialized concurrent refresh: Tasks 2–3.
- One active session per user and new-login replacement: Tasks 2–4.
- Login/register maintain JSON compatibility and set cookie: Tasks 4–5.
- Refresh/logout routes, idempotent logout, and generic failures: Tasks 5–6.
- HttpOnly, SameSite, Secure, CORS credentials, and origin validation: Task 5.
- JWT filter bypass and preserved protected-route authorization: Task 6.
- Cleanup and MySQL Flyway migration: Tasks 2 and 7.
- Postman guidance and full test suite: Task 8.
- Access JWT may remain usable for up to 15 minutes after logout: document in README in Task 8 and preserve in API/security tests.
