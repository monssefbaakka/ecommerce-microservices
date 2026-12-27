# ADR 0010: Contracts between the services as files read by the tests of both sides

- **Status:** accepted
- **Date:** 2026-12-27

## Context

The services call each other on `/internal` endpoints and exchange ten types of events. Each side describes the
other one by itself: a record for the answer, a WireMock stub, a JSON string in a test. A field renamed in
order-service left the tests of payment-service green, with their old copy. Only the end-to-end test could see it,
at the end of the CI, and only on the path it follows: none of the HR events is on it.

The services are separate Maven projects, without a parent or a shared module, in one repository.

## Decision

Each contract is a JSON file in [contracts/](../../contracts) at the root of the repository. The tests of the two
services read the same file: the consumer must work with it, the provider must produce it.

- A contract holds only the fields the consumer uses. The comparison on the provider side allows others.
- The tests ask for every contract of their service, and fail on one they do not know.
- The class that reads the files (`Contracts`, in the test sources) is copied in each service, like the rest of
  what they have in common.

## Alternatives not chosen

- **Spring Cloud Contract:** the provider publishes a jar of stubs the consumer downloads. It needs a Maven
  repository, and an order between the builds that now run in parallel.
- **Pact:** made for teams with separate repositories. It needs a broker to exchange the contracts, one more thing
  to run, when a commit already holds both sides.
- **A shared module with the DTOs:** one version for all the services, to be released together: what separate
  projects avoid.

## Consequences

- A change that breaks another service fails in the unit tests of that service, in seconds and without Docker.
- A build needs the whole repository, not the folder of the service alone. The Docker images are not concerned:
  they do not run the tests.
- The contracts say nothing of what is behind the format: the services are mocks in the provider tests. Their own
  integration tests and the end-to-end test cover it.
- If a service moves to its own repository, the files need another way to travel: Pact is then the first to look at.
