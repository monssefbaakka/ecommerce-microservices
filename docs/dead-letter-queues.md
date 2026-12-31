# Dead letter queues

A service that fails to handle an event tries it 5 times (1, 2, 4 then 8 s apart). After that, RabbitMQ moves it to
the dead letter queue of the service, `<queue>.dlq`, so that the next events go on. Nothing reads that queue: the
event waits there, and the alert `DeadLetters` is sent after a minute
([Alerts](observability.md#alerts-prometheus-and-alertmanager)).

| Queue | What has not happened |
|---|---|
| `order-service.payment-succeeded` | An order paid by its customer is still `PENDING`. **The most urgent**: once the order has expired, the replay can only refund it |
| `payment-service.payment-rejected` | A customer charged for a cancelled order is not refunded |
| `product-service.order-cancelled` | The units of a cancelled order are not back in stock |
| `notification-service.events` | An email was not sent |
| `hr-sync-service.employee-created` | A new employee is not in SAP |

## What to do

On the server, in the `infra/` folder; on a laptop too, with the stack running.

1. **Which queue, how many events**

   ```bash
   ./dlq.sh list
   ```

2. **What they are**: the first 10, left where they are. `payload` is the event, `message_id` its id

   ```bash
   ./dlq.sh show product-service.order-cancelled
   ```

3. **Why they failed**: the exception is in the logs of the service, once per attempt

   ```bash
   docker logs ecommerce-product-service 2>&1 | grep -A 5 "Execution of Rabbit message listener failed"
   ```

4. **Fix the cause.** Replayed before that, they fail again. A database or SAP that was down: check that it is back.
   A bug, or an event version the service does not know: deploy the fix first.

5. **Replay them**: all the events of the queue go back to the service

   ```bash
   ./dlq.sh replay product-service.order-cancelled
   ./dlq.sh list    # 20 s later: one that failed again is back
   ```

An event that will never be handled, and that you have looked at, is deleted with its whole queue. **This cannot be
undone**: keep the output of `./dlq.sh show` first (10 events at most).

```bash
docker exec ecommerce-rabbitmq rabbitmqctl purge_queue product-service.order-cancelled.dlq
```

## Is it safe to replay?

- **No event is lost.** The replay is a shovel of RabbitMQ: an event leaves the dead letter queue once the broker
  has it in the other one. Cut half way, the rest is still there. The *Move messages* button of the management UI
  (`http://localhost:15672`) does the same.
- **Nothing is done twice.** An event keeps its id, and each service handles an id once; a refund is made once. The
  ids are kept 30 days (`processed-events.retention`): replay within that time.
- **Only this service gets it**, not the others that read the same event.
- **The order is not kept** with the events that arrived since. The services do not rely on it: a payment that comes
  after the cancellation of its order is refunded.

The end-to-end job of the CI goes through all of it on every pull request
([e2e/dlq_replay.py](../e2e/dlq_replay.py)): an event in a dead letter queue, the alert email, the replay.
