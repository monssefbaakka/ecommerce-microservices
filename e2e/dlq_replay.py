#!/usr/bin/env python3
"""
What happens to an event nobody could handle, on the running stack (docs/dead-letter-queues.md):

    an event in the dead letter queue of notification-service -> Prometheus sees it, Alertmanager sends its email
    -> infra/dlq.sh shows it, then replays it -> the customer gets their email, the queue is empty

Run it like shop_scenario.py, whose settings and helpers it uses. It takes about two minutes: the alert waits for
one, and Alertmanager for 30 s more, to group the alerts.
"""
import json
import os
import pathlib
import subprocess
import sys
import uuid

from shop_scenario import MAILPIT, RABBITMQ, CheckFailed, call, check, emails_to, eventually, expect, step

PROMETHEUS = os.environ.get("PROMETHEUS_URL", "http://localhost:9090")
RABBITMQ_ACCOUNT = ("ecommerce", os.environ.get("RABBITMQ_PASSWORD", "ecommerce"))
ALERT_EMAIL_TO = os.environ.get("ALERT_EMAIL_TO", "ops@example.com")
DLQ_SH = pathlib.Path(__file__).resolve().parent.parent / "infra" / "dlq.sh"
QUEUE = "notification-service.events"
SERVICES = 8   # those Prometheus reads, the gateway included


def dlq(*arguments):
    result = subprocess.run(["sh", str(DLQ_SH), *arguments], capture_output=True, text=True, timeout=90)
    check(result.returncode == 0, f"dlq.sh {' '.join(arguments)}: {result.stderr}")
    return result.stdout


def waiting():
    counts = dict(reversed(line.split("\t")) for line in dlq("list").splitlines())
    return int(counts[f"{QUEUE}.dlq"])


def services_up():
    response = call("GET", f"{PROMETHEUS}/api/v1/query?query=count(up%7Bjob%3D%22services%22%7D%3D%3D1)")
    result = response.body["data"]["result"]
    return bool(result) and int(result[0]["value"][1]) == SERVICES


def scenario():
    eventually(services_up, f"the {SERVICES} services read by Prometheus")
    step(f"Prometheus reads the {SERVICES} services")

    check(waiting() == 0, f"{QUEUE}.dlq is empty at the start")
    customer = f"dlq-{uuid.uuid4().hex[:8]}@example.com"
    event = {"orderId": 4242, "userEmail": customer, "total": 19.9}
    # As the broker leaves it there: the name of the queue as routing key, the properties of the outbox unchanged
    response = call("POST", f"{RABBITMQ}/api/exchanges/%2F/amq.default/publish", basic_auth=RABBITMQ_ACCOUNT, body={
        "routing_key": f"{QUEUE}.dlq", "payload": json.dumps(event), "payload_encoding": "string",
        "properties": {"message_id": str(uuid.uuid4()), "type": "order.placed", "delivery_mode": 2,
                       "content_type": "application/json"}})
    expect(response, 200, "publish to the dead letter queue")
    check(response.body["routed"], "the event is in the dead letter queue", response)
    step(f"an event in {QUEUE}.dlq")

    eventually(lambda: any(f"{QUEUE}.dlq" in subject or "DeadLetters" in subject
                           for subject in emails_to(ALERT_EMAIL_TO)),
               f"the email of the alert to {ALERT_EMAIL_TO} in Mailpit ({MAILPIT})", timeout=240)
    step(f"the alert DeadLetters sent to {ALERT_EMAIL_TO}")

    check(customer in dlq("show", QUEUE), "dlq.sh show gives the content of the event")
    check(waiting() == 1, "the event shown is still in the dead letter queue")
    dlq("replay", QUEUE)
    eventually(lambda: emails_to(customer), "the email of the replayed event in Mailpit")
    check(waiting() == 0, "the dead letter queue is empty after the replay")
    step("the event replayed: its customer has their email, the dead letter queue is empty")


def main():
    try:
        scenario()
    except CheckFailed as failure:
        print(f"FAILED: {failure}", file=sys.stderr)
        sys.exit(1)
    print("OK")


if __name__ == "__main__":
    main()
