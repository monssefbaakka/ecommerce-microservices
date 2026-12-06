# ADR 0008: RS256 user tokens, and a separate key for the SERVICE tokens

- **Status:** accepted
- **Date:** 2026-12-04
- **Issue:** #137

## Context

Until now one HMAC key, `JWT_SECRET`, did everything. auth-service signed the user tokens with it.
product-service, order-service and payment-service checked them with it. order-service and payment-service also
signed with it the `SERVICE` tokens they send to `/internal/**`.

With HMAC, a key that can check a token can also sign one. Four services held the key that could write an ADMIN
token for the whole platform, and three of them never needed to issue a user token. A leak of the environment of
any of them, through a log line, a backup, a heap dump or a dependency, would give an attacker every account.

## Decision

**User tokens are signed with RS256. Only auth-service holds the private key. The `SERVICE` tokens get an HMAC key
of their own.**

- `JWT_PRIVATE_KEY` (RSA, 2048 bits at least) goes to auth-service only. It signs the user tokens and checks them
  with its public half.
- `JWT_PUBLIC_KEY` goes to product-service, order-service and payment-service. It checks a user token but cannot
  sign one.
- `SERVICE_TOKEN_SECRET` (HS256, 256 bits at least) goes to the services that send each other `SERVICE` tokens:
  order-service and payment-service sign with it, product-service and order-service check with it.
- The checking side picks the key from the `alg` of the token and accepts only two algorithms: `RS256` (user)
  and `HS256` (service). Each key vouches for its own kind of token only. An HS256 token must have the role
  `SERVICE`. An RS256 token must not, since auth-service never issues it. Any other algorithm, an unsigned token,
  or an HMAC token signed with the public key as its secret is refused.
- The keys have no default in `application.yml` (CI checks it), and a service stops at startup if a key is
  missing, unreadable or too short. The local Docker Compose file carries dev-only keys, public on GitHub. The
  production file requires the real ones in `infra/.env`.
- A key is given as one line of Base64 (DER), which fits in `.env`, or as PEM.

## Alternatives not chosen

- **JWKS endpoint on auth-service.** The services would fetch the public key from auth-service at startup and
  when it changes, and keys could rotate without a redeploy. It brings a startup dependency on auth-service, a
  cache and its refresh, and failure modes when auth-service is down. With one server and one deploy for
  everything, setting the key in `.env` is enough. A JWKS endpoint can come later, without changing the tokens.
- **RS256 for the SERVICE tokens too, one key pair per service.** Every called service would hold the public
  keys of every caller. That means more keys to create and pass around, for endpoints the gateway does not even
  route. A shared HMAC key between the services that call each other limits a leak to `/internal/**`, which is
  the point.
- **Keep one key, and make the services that only check tokens refuse ADMIN.** That breaks the catalog admin in
  product-service, and still leaves the key able to sign anything.

## Consequences

- A leaked environment of product-service, order-service or payment-service no longer gives any account. Its
  `SERVICE_TOKEN_SECRET` opens `/internal/**` (stock reservations, order summaries), which is only reachable from
  inside the backend network. The private key, in auth-service alone, is the one that must never leak.
- The tokens issued before the change are refused: users log in again once.
- The server's `infra/.env` must get `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY` and `SERVICE_TOKEN_SECRET` before the
  first deploy with this change, or `docker compose` stops before starting anything
  ([deployment](../deployment.md#2-secrets-on-the-server-only)). `JWT_SECRET` can then be removed.
- Changing the key pair means changing two variables and redeploying, which logs everyone out. That is fine for a
  key changed after a leak, not for routine rotation (see JWKS above).
- An RS256 signature is slower to make than an HMAC one, but it is made once per login. Checking it costs
  about 0.1 ms per request, which is negligible next to the database call.
