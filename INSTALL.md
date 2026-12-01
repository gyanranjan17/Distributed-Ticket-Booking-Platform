# FlashSeat admin and session update

Overlay the contents at the flashseat repository root, not inside frontend. Back up local changes first. No existing migration or pom is replaced. Auth SecurityConfig retains ERROR dispatch permission, but its formatting is based on the older archive.

Stop Auth, Booking, Gateway and Next.js. Keep Payment, PostgreSQL, Redis and Kafka running. In the Git Bash session with the existing auth DB and RSA variables, export `FLASHSEAT_COOKIE_SECURE=false` for local HTTP only. Restart Auth, Booking (dev), Gateway and Next.js. Flyway applies V4 automatically. Use HTTPS and omit that environment override in production.

Existing events/shows have NULL creator_id. Create a new event and show as ADMIN to test. To claim a known legacy event/show, verify the actual administrator ID in flashseat_auth and explicitly update the corresponding event and shows rows in flashseat; do not mass-assign unknown ownership.

Run Maven tests in auth-service, booking-service and gateway-service, and `npx tsc --noEmit` / `npm run build` in frontend. Then from root run `python scripts/admin-session-smoke.py` and existing `python scripts/auth-security-e2e.py`. The new test uses the frontend proxy and creates persistent local test records. Browser test reload, logout, mobile navigation and same-show reentry.

Limits: new inventory endpoint serializes its own operations per show; legacy seat assignment endpoint still exists for compatibility and does not share the new lock/capacity checks. Do not use legacy assignment concurrently with bulk generation. Multi-tab refresh races and revocation of already issued access tokens are not addressed. Cookie is HttpOnly, SameSite Strict and Secure by default; custom request header is required for browser auth. Local HTTP is not safe for real credentials. No full compilation or runtime testing was possible in the authoring environment.
