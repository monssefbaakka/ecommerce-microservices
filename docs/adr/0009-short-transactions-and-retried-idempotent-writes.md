# ADR 0009: No transaction during a remote call, and idempotent writes sent again

- **Status:** accepted; changes the retry rule of the writes of order-service in [ADR 0002](0002-circuit-breaker-and-retries-around-feign-calls.md)
- **Date:** 2026-12-14

## Context

Two weaknesses showed up when product-service is slow or drops a connection.

**The database pool of order-service depended on product-service.** Placing an order opened a transaction, locked the
cart, then called product-service twice (the products, then the reservation), each call up to 5 s. The cart did the
same: each `GET /api/cart` held a connection while it asked for the names and prices. With the default pool of 10,
ten users waiting for a slow product-service were enough to block every other request of order-service, the order
history included, although it does not need product-service. The circuit breaker only helps after 5 slow calls have
ended, too late for a burst. `SlowProductServiceIT` reproduces it: with 12 requests waiting, the last 2 never got a
connection.

**A reservation was never sent again once it may have been received.** ADR 0002 decided so because a reservation
sent twice took the units twice, and noted that a request id would lift this. Reservations have had an id since:
product-service takes the units of an id once and gives the same answer again, gives them back once, and refuses an
id that arrives after its release. The rule stayed, so one dropped connection still failed an order.

## Decision

**No transaction is open during a call to product-service**, for a request of a user.

- `OrderPlacement` reads the cart, asks for the products, records the reservation, reserves, and only then opens a
  transaction to save the order. That transaction locks the cart and compares it with what was reserved:
  - the same: the order is saved, the cart emptied;
  - empty: a second click on "order", **400**;
  - different: changed in another tab, **409**. The user checks the cart and orders again.

  When the order is not saved, the units go back, right away or by `ReservationSweeper`.
- `CartService` calls product-service before and after its transaction, never inside. A cart is read with its lines in
  one query (`@EntityGraph`), so it can be shown once the transaction is over.

**The idempotent writes are sent again like the reads:** after a refused or dropped connection, a 5xx or no instance,
3 attempts at most, never after a timeout. `RemoteCalls.write` becomes `idempotentWrite`: the name says what a call
must guarantee to go through it. `RequestNeverSent` is removed from order-service, nothing uses it any more.

## Alternatives not chosen

- **A larger pool:** moves the limit, and every connection costs memory in the PostgreSQL shared by all the services.
- **A bulkhead (Resilience4j) around product-service:** limits how many requests wait for it, but refuses some of them
  while the database is idle. Can be added later to protect the threads.
- **Ordering the cart as it was read, whatever it became:** no 409, but the lines added meanwhile would either vanish
  or be ordered without the user having seen them in the order.
- **A saga, the order saved first and the stock reserved by an event:** no remote call at all in the request, but the
  user would no longer know at once that a product is out of stock.
- **Retrying after a timeout too:** safe with the id, but three timeouts of 5 s reach the 15 s of the gateway.

## Consequences

- A slow product-service slows down what needs it, and nothing else in order-service.
- Two clicks on "order" may both reserve the units for a moment, where the second one used to wait for the cart. Its
  units go back at once, but with little stock left it can get a **409** (not enough stock) instead of a **400**, and
  another customer can be refused the units it holds meanwhile. One order is placed in every case.
- `ReservationSweeper` still calls product-service under the lock of one row: one connection at most per instance, in
  the background, which keeps an order from being saved while its reservation is released.
- Every new write to product-service must be idempotent before it goes through `RemoteCalls`.
