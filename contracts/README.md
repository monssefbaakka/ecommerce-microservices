# Contracts between the services

What one service relies on in another, one JSON file each, read by the tests of **both sides**. A field renamed on
one side only fails the build of a service, instead of breaking the stack. Why files and not Pact or Spring Cloud
Contract: [ADR 0010](../docs/adr/0010-contracts-as-shared-files.md).

| Folder | One file is | The side that calls or reads | The side that answers or publishes |
|---|---|---|---|
| [http/](http) | A request to an `/internal` endpoint and its answer | Its Feign client sends this exact request to a WireMock, and understands the answer | Its controller, given this request, answers this status and at least these fields |
| [events/](events) | The payload of an event of RabbitMQ | Its listener finds every field it reads in the payload | The event it writes to the outbox has at least these fields |

A contract holds only what the other side **uses**: a producer may send more, and add fields freely.

The tests are the `*Contract*Test` classes, without Docker:

```bash
cd services/order-service
./mvnw test -Dtest="*Contract*Test"
```

## Changing one

- **A new call or event:** add its file. The tests ask for all the contracts of their service, so both sides fail
  ("No test for the contract ...") until each has its case.
- **A field a reader now needs:** add it to the contract. The producer fails until it sends it.
- **Renaming or removing a field:** not in one step, the two services are not replaced at the same instant. Send
  both fields, move the readers to the new one, then remove the old one from the contract and the producer.
