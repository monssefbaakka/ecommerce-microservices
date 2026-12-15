#!/usr/bin/env python3
"""End-to-end test of the shop, on the whole stack started by Docker Compose.

What no test of a single service can see: the gateway routes, the tokens of auth-service accepted by the
other services, the Feign calls between them, the events through RabbitMQ and the emails they end in.
A customer buys through the gateway, like the frontend does:

    register, log in -> cart -> order -> card declined, then accepted -> PAID -> second order cancelled
    -> the four emails in Mailpit -> no event in a dead letter queue

Run it once the stack is up, with an ADMIN account (docs/development.md#end-to-end-test):

    export ADMIN_EMAIL=admin@example.com ADMIN_PASSWORD=admin-pass   # or both in infra/.env, read by both commands
    docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
    python3 e2e/shop_scenario.py

Python 3.10 or later, standard library only. Each run creates its own customer, category and product: it can be
run again on the same stack. Exit code 0 when everything passed, 1 at the first check that failed.
"""

import base64
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from decimal import Decimal

GATEWAY = os.environ.get("GATEWAY_URL", "http://localhost:8090")
FRONTEND = os.environ.get("FRONTEND_URL", "http://localhost:3000")
MAILPIT = os.environ.get("MAILPIT_URL", "http://localhost:8025")
RABBITMQ = os.environ.get("RABBITMQ_MANAGEMENT_URL", "http://localhost:15672")
RABBITMQ_USER = os.environ.get("RABBITMQ_USER", "ecommerce")
RABBITMQ_PASSWORD = os.environ.get("RABBITMQ_PASSWORD", "ecommerce")

# How long to wait for what happens later: a route the gateway does not know yet, an event not consumed yet
ROUTES_TIMEOUT = float(os.environ.get("E2E_ROUTES_TIMEOUT", "180"))
EVENTS_TIMEOUT = float(os.environ.get("E2E_EVENTS_TIMEOUT", "60"))

ACCEPTED_CARD = "4242424242424242"
DECLINED_CARD = "4000000000000002"  # ends with 0002: payment-service declines it


class CheckFailed(Exception):
    pass


class Response:
    def __init__(self, status, body, text):
        self.status = status
        self.body = body  # parsed JSON, or None
        self.text = text

    def __repr__(self):
        return f"HTTP {self.status} {self.text[:500]}"


def call(method, url, token=None, body=None, basic_auth=None):
    """One HTTP request. Never raises on a 4xx or 5xx: the status is checked by the caller."""
    data = None if body is None else json.dumps(body).encode()
    request = urllib.request.Request(url, data=data, method=method)
    request.add_header("Accept", "application/json")
    if data is not None:
        request.add_header("Content-Type", "application/json")
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    if basic_auth:
        credentials = base64.b64encode(f"{basic_auth[0]}:{basic_auth[1]}".encode()).decode()
        request.add_header("Authorization", f"Basic {credentials}")
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            status, raw = response.status, response.read()
    except urllib.error.HTTPError as error:
        status, raw = error.code, error.read()
    except (urllib.error.URLError, ConnectionError, TimeoutError) as error:
        # Not up yet, or gone: a status no check expects, so that the waits below keep trying
        return Response(0, None, str(error))
    text = raw.decode(errors="replace")
    try:
        # Prices as Decimal: 399.98 stays 399.98, not 399.97999...
        parsed = json.loads(text, parse_float=Decimal) if text else None
    except json.JSONDecodeError:
        parsed = None
    return Response(status, parsed, text)


def api(method, path, token=None, body=None):
    return call(method, GATEWAY + path, token, body)


def expect(response, status, what):
    if response.status != status:
        raise CheckFailed(f"{what}: expected HTTP {status}, got {response!r}")
    return response.body


def check(condition, what, response=None):
    if not condition:
        raise CheckFailed(what if response is None else f"{what}: {response!r}")


def eventually(probe, what, timeout=EVENTS_TIMEOUT):
    """Calls probe() until it returns something true, for at most timeout seconds. Returns that value."""
    deadline = time.monotonic() + timeout
    last = None
    while True:
        last = probe()
        if last and not isinstance(last, Response):
            return last
        if time.monotonic() > deadline:
            raise CheckFailed(f"{what}, still not true after {timeout:.0f} s (last: {last!r})")
        time.sleep(1)


def step(text):
    print(f"  - {text}", flush=True)


def wait_for_routes():
    """The gateway is healthy before it has fetched every service from Eureka: until then, a route gives 503.
    Each answer below comes from the service itself, not from the gateway"""
    routes = [
        ("POST", "/api/auth/login", {}, 400, "auth-service"),   # no email nor password
        ("GET", "/api/products", None, 200, "product-service"),
        ("GET", "/api/cart", None, 401, "order-service"),       # no token
        ("GET", "/api/payments", None, 401, "payment-service"),
    ]
    for method, path, body, status, service in routes:
        def probe():
            response = api(method, path, body=body)
            return response.status == status or response
        eventually(probe, f"{service} reached through the gateway ({method} {path} -> {status})", ROUTES_TIMEOUT)
        step(f"{service} answers through the gateway")


def log_in(email, password):
    body = expect(api("POST", "/api/auth/login", body={"email": email, "password": password}), 200,
                  f"log in as {email}")
    check(body.get("tokenType") == "Bearer" and body.get("token"), "a token in the answer of the login")
    return body["token"]


def order_status(token, order_id):
    return expect(api("GET", f"/api/orders/{order_id}", token), 200, f"read order {order_id}")["status"]


def product_stock(product_id):
    return expect(api("GET", f"/api/products/{product_id}"), 200, f"read product {product_id}")["stock"]


def emails_to(address):
    query = urllib.parse.quote(f'to:"{address}"')
    response = call("GET", f"{MAILPIT}/api/v1/search?query={query}&limit=50")
    expect(response, 200, "search the emails in Mailpit")
    return {message["Subject"] for message in response.body.get("messages") or []}


def from_env_file(name):
    """A variable of infra/.env, the file Compose reads: the ADMIN account given to auth-service is there"""
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "infra", ".env")
    if not os.path.isfile(path):
        return None
    with open(path, encoding="utf-8") as env_file:
        for line in env_file:
            key, _, value = line.strip().partition("=")
            if key == name:
                return value.strip().strip("\"'") or None
    return None


def scenario():
    admin_email = os.environ.get("ADMIN_EMAIL") or from_env_file("ADMIN_EMAIL")
    admin_password = os.environ.get("ADMIN_PASSWORD") or from_env_file("ADMIN_PASSWORD")
    if not admin_email or not admin_password:
        raise CheckFailed("ADMIN_EMAIL and ADMIN_PASSWORD must be set (in the shell or in infra/.env), with the "
                          "values given to auth-service")

    print("Stack", flush=True)
    wait_for_routes()
    frontend = call("GET", FRONTEND + "/")
    check(frontend.status == 200 and "<html" in frontend.text.lower(), "the frontend serves its page", frontend)
    expect(call("GET", FRONTEND + "/api/products"), 200, "the frontend sends /api to the gateway")
    step("the frontend serves the shop and sends /api to the gateway")

    print("Catalog (ADMIN)", flush=True)
    admin = log_in(admin_email, admin_password)
    run = time.strftime("%Y%m%d%H%M%S") + f"-{os.getpid()}"
    category = expect(api("POST", "/api/categories", admin, {"name": f"E2E {run}", "description": "End-to-end test"}),
                      201, "create a category")
    product = expect(api("POST", "/api/products", admin, {
        "name": f"E2E phone {run}", "description": "End-to-end test", "price": 199.99,
        "categoryId": category["id"], "stock": 5,
    }), 201, "create a product")
    product_id = product["id"]
    step(f"product {product_id}: 5 units at 199.99")

    print("Customer", flush=True)
    email = f"e2e-{run}@example.com"
    password = "e2e-password"
    expect(api("POST", "/api/auth/register", body={"email": email, "password": password}), 201, "register")
    customer = log_in(email, password)
    expect(api("POST", "/api/categories", customer, {"name": f"Refused {run}", "description": "USER"}), 403,
           "a USER cannot write the catalog")
    step(f"{email} registered and logged in, refused on the catalog (403)")

    print("Order and payment", flush=True)
    cart = expect(api("POST", "/api/cart/items", customer, {"productId": product_id, "quantity": 2}), 200,
                  "put 2 units in the cart")
    check(cart["total"] == Decimal("399.98"), "cart total 399.98", cart)
    order = expect(api("POST", "/api/orders", customer), 201, "place the order")
    order_id = order["id"]
    check(order["status"] == "PENDING" and order["total"] == Decimal("399.98"), "order PENDING, total 399.98", order)
    cart = expect(api("GET", "/api/cart", customer), 200, "read the cart")
    check(cart["items"] == [], "the cart is empty once ordered", cart)
    check(product_stock(product_id) == 3, "product-service reserved the 2 units (stock 3)")
    step(f"order {order_id} PENDING, 399.98, 2 units reserved")

    declined = expect(api("POST", "/api/payments", customer, {"orderId": order_id, "cardNumber": DECLINED_CARD}),
                      201, "pay with the declined card")
    check(declined["status"] == "DECLINED", "payment DECLINED", declined)
    check(order_status(customer, order_id) == "PENDING", "the order stays PENDING after a declined card")
    step("card declined, order still PENDING")

    paid = expect(api("POST", "/api/payments", customer, {"orderId": order_id, "cardNumber": ACCEPTED_CARD}),
                  201, "pay with the accepted card")
    check(paid["status"] == "SUCCEEDED" and paid["amount"] == Decimal("399.98") and paid["cardLast4"] == "4242",
          "payment SUCCEEDED, 399.98, card 4242", paid)
    eventually(lambda: order_status(customer, order_id) == "PAID", f"order {order_id} PAID")
    expect(api("POST", "/api/payments", customer, {"orderId": order_id, "cardNumber": ACCEPTED_CARD}), 409,
           "pay a PAID order again")
    expect(api("POST", "/api/payments", admin, {"orderId": order_id, "cardNumber": ACCEPTED_CARD}), 404,
           "pay the order of another user")
    step(f"payment {paid['id']} SUCCEEDED, order PAID, paid only once")

    print("Cancellation", flush=True)
    expect(api("POST", "/api/cart/items", customer, {"productId": product_id, "quantity": 1}), 200,
           "put 1 unit in the cart")
    cancelled_id = expect(api("POST", "/api/orders", customer), 201, "place a second order")["id"]
    check(product_stock(product_id) == 2, "the second order reserved 1 unit (stock 2)")
    cancelled = expect(api("POST", f"/api/orders/{cancelled_id}/cancel", customer), 200, "cancel it")
    check(cancelled["status"] == "CANCELLED", "order CANCELLED", cancelled)
    eventually(lambda: product_stock(product_id) == 3, "the unit given back to product-service (stock 3)")
    expect(api("POST", f"/api/orders/{order_id}/cancel", customer), 409, "cancel the PAID order")
    step(f"order {cancelled_id} cancelled, its unit back in stock")

    print("Events", flush=True)
    expected = {f"Commande n°{order_id} enregistrée", f"Commande n°{order_id} payée",
                f"Commande n°{cancelled_id} enregistrée", f"Commande n°{cancelled_id} annulée"}
    eventually(lambda: expected <= emails_to(email), f"the emails {sorted(expected)} in Mailpit")
    step("notification-service sent the 4 emails of the orders")

    def dead_letters():
        response = call("GET", f"{RABBITMQ}/api/queues", basic_auth=(RABBITMQ_USER, RABBITMQ_PASSWORD))
        expect(response, 200, "list the RabbitMQ queues")
        return {queue["name"]: queue.get("messages", 0) for queue in response.body if queue["name"].endswith(".dlq")}
    dlq = dead_letters()
    check(dlq, "the dead letter queues exist", dlq)
    check(not any(dlq.values()), "no event in a dead letter queue", dlq)
    step(f"no event in the {len(dlq)} dead letter queues")


def main():
    started = time.monotonic()
    try:
        scenario()
    except CheckFailed as failure:
        print(f"\nFAILED: {failure}", file=sys.stderr, flush=True)
        return 1
    print(f"\nPassed in {time.monotonic() - started:.0f} s", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
