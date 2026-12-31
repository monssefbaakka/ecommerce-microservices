# API reference

Every URL below goes through the gateway (`http://localhost:8090` locally, the public domain on the server).
Each service also serves its own Swagger UI: auth-service on `:8081`, product-service on `:8082`, order-service on
`:8083`, payment-service on `:8084`, hr-service on `:8086`, hr-sync-service on `:8087` (`/swagger-ui.html`). Ready-to-run requests: [requests.http](requests.http).

## Auth

| Method | URL | Description | Codes |
|---|---|---|---|
| POST | /api/auth/register | Create an account (role USER) | 201, 400, 409, 429 |
| POST | /api/auth/login | Log in and get a JWT | 200, 400, 401, 429 |

Request body: `{ "email": "john@example.com", "password": "secret123" }`.
The password must be 8 to 72 characters long. It is stored hashed (BCrypt) and never returned.

Login takes the same body and returns:

```json
{ "token": "eyJhbGciOiJSUzI1NiJ9...", "tokenType": "Bearer", "expiresIn": 3600 }
```

The token is signed with RS256 by auth-service, the only service with the private key. The other services check it
with the public key, which cannot sign a token. It holds the email (`sub`) and the role (`role`), and expires after 1 h.
An unknown email and a wrong password return the same 401, so the API does not reveal which accounts exist.

Through the gateway, `register` and `login` share a limit per client IP address: 10 requests in a row, then one
more every 6 s. Past it, the gateway answers **429** (`"Trop de tentatives. Réessaie dans une minute."`) without
calling auth-service, so a password cannot be tried in a loop. Every answer of `/api/auth/**` carries
`X-RateLimit-Remaining`, the requests left. The client IP is the last `X-Forwarded-For` entry, written by Caddy
(or the nginx of the frontend locally), else the address of the connection.

| Variable (api-gateway) | Role | Default |
|---|---|---|
| `AUTH_RATE_LIMIT_CAPACITY` | Requests in a row per client IP | `10` |
| `AUTH_RATE_LIMIT_PERIOD` | Time for an empty bucket to fill again, one request at a time | `1m` |

| Variable | Role | Default |
|---|---|---|
| `JWT_PRIVATE_KEY` | auth-service: RSA private key, 2048 bits at least, PKCS#8, one line of Base64 (DER) or PEM | none: the service stops at startup without it |
| `JWT_PUBLIC_KEY` | the other services: its public half, X.509, one line of Base64 (DER) or PEM | none |
| `SERVICE_TOKEN_SECRET` | product-, order-, payment-, hr- and hr-sync-service: key of the `SERVICE` tokens of `/internal/**`, Base64, 256 bits at least | none |
| `JWT_EXPIRATION` | Lifetime of the token (`30m`, `1h`, `1d`...) | `1h` |

> The services have no default key. Only the local Docker Compose file sets dev-only keys, public on GitHub, so
> that `docker compose up` works as is: set your own anywhere else (the production Compose file requires them,
> see [deployment](deployment.md#2-secrets-on-the-server-only) for the `openssl` commands).

To authenticate, send the token in the header of each request:

    Authorization: Bearer eyJhbGciOiJSUzI1NiJ9...

A filter (`JwtAuthenticationFilter`) checks the signature and the expiry date, then authenticates the request with the email and role of the token, without a database call.
Only RS256 tokens from auth-service and the HS256 `SERVICE` tokens the services sign for each other are accepted: a token signed with the service key must have the role `SERVICE`, one signed by auth-service must not ([ADR 0008](adr/0008-rs256-user-tokens-and-a-separate-service-key.md)).
The API is stateless: no session, no cookie. A missing, invalid or expired token leaves the request anonymous.

## Roles and access

| Endpoints | Access |
|---|---|
| `POST /api/auth/register`, `POST /api/auth/login` | Public |
| `GET /api/categories/**`, `GET /api/products/**` | Public |
| `POST`, `PUT`, `DELETE` on `/api/categories/**` and `/api/products/**` | `ADMIN` |
| Swagger UI, `/v3/api-docs` | Public |
| `GET /api/hr/departments/**`, `GET /api/hr/positions/**`, `GET /api/hr/employees/me/**` | `EMPLOYEE`, `MANAGER`, `HR_ADMIN` |
| `GET /api/hr/employees`, `GET /api/hr/employees/{id}` | `MANAGER` (their direct reports), `HR_ADMIN` |
| `POST /api/hr/attendance/check-in`, `POST /api/hr/attendance/check-out` | `EMPLOYEE`, `MANAGER`, `HR_ADMIN` (for themselves) |
| `GET /api/hr/employees/{id}/attendance`, `.../attendance/summary`, `.../availability` | `MANAGER` (themselves and their direct reports), `HR_ADMIN` |
| `GET /api/hr/payroll/{employeeId}/{year}/{month}` and its `/pdf` | `EMPLOYEE`, `MANAGER`, `HR_ADMIN` (their own payslip; `HR_ADMIN` all of them) |
| `GET /api/hr/employees/{id}/tasks`, `PATCH /api/hr/employees/{id}/tasks/{taskId}` | `MANAGER` (reads their own and their direct reports' tasks, ticks their direct reports'), `HR_ADMIN` |
| Every other `/api/hr/**` endpoint (writes, contracts, generating a payslip) | `HR_ADMIN` |
| `/api/cart/**`, `/api/orders/**`, `/api/payments/**` and everything else | Logged in (any role) |

Without a valid token, a protected endpoint returns **401**. With a valid token but the wrong role, it returns **403**.
Both answers use the same JSON format as the other errors (`status`, `error`, `message`, `path`).

Registering always creates a `USER` account. `EMPLOYEE`, `MANAGER` and `HR_ADMIN` are the roles of the HR module:
no endpoint gives them yet, they are set in `users.role`. To get an `ADMIN` account, start the application with:

| Variable | Role |
|---|---|
| `ADMIN_EMAIL` | Email of the admin account created at start-up |
| `ADMIN_PASSWORD` | Its password (8 to 72 characters) |

```bash
ADMIN_EMAIL=admin@example.com ADMIN_PASSWORD=admin-pass ./mvnw spring-boot:run
```

The account is created only if both variables are set and the email is free. An existing account is never promoted to ADMIN.

In Swagger UI, click **Authorize** and paste the token (without `Bearer `) to call the protected endpoints.

## Categories

> Served by product-service. Its Swagger UI is on `http://localhost:8082/swagger-ui.html`.

| Method | URL | Description | Codes |
|---|---|---|---|
| GET | /api/categories | List the categories | 200 |
| GET | /api/categories/{id} | One category | 200, 404 |
| POST | /api/categories | Create a category | 201, 400, 409 |
| PUT | /api/categories/{id} | Update a category | 200, 404, 409 |
| DELETE | /api/categories/{id} | Delete a category | 204, 404, 409 |

## Products

| Method | URL | Description | Codes |
|---|---|---|---|
| GET | /api/products | Paged list, with search and filter | 200 |
| GET | /api/products/{id} | One product | 200, 404 |
| POST | /api/products | Create a product | 201, 400, 404 |
| PUT | /api/products/{id} | Update a product, except its stock | 200, 400, 404 |
| POST | /api/products/{id}/stock-adjustments | Add units to the stock, or remove some | 200, 400, 404, 409 |
| DELETE | /api/products/{id} | Delete a product | 204, 404 |

Body of `POST /api/products` (`PUT`: the same without `stock`):

```json
{ "name": "iPhone 15", "description": "128 GB", "price": 999.99, "categoryId": 1, "stock": 25 }
```

`stock` is the number of units available. It is required at creation and cannot be negative (400 otherwise). It is returned with each product.
Placing an order lowers it automatically, so the value an ADMIN has on screen may already be old: `PUT` never changes it (**400** if `stock` is sent), and
`POST /api/products/{id}/stock-adjustments` takes a difference, `{ "delta": 25 }` or `{ "delta": -3 }`, applied to the current stock under a row lock.
**409** if fewer units are left than removed.

### Parameters of `GET /api/products`

| Parameter | Type | Description | Default |
|---|---|---|---|
| name | string | Partial match on the name (case-insensitive) | - |
| categoryId | number | Filter by category | - |
| page | number | Page number (starts at 0) | 0 |
| size | number | Items per page | 10 |
| sort | string | Sort, for example `price,desc` | id |

Example:

    GET /api/products?name=phone&categoryId=1&page=0&size=5&sort=price,desc

## Cart

> Served by order-service. Its Swagger UI is on `http://localhost:8083/swagger-ui.html`.

Each logged-in user has a single cart, created on the first addition. The email of the token picks the cart: a user can only see or change their own.

| Method | URL | Description | Codes |
|---|---|---|---|
| GET | /api/cart | My cart (empty if it does not exist yet) | 200, 401 |
| POST | /api/cart/items | Add a product, or raise its quantity if it is already there | 200, 400, 401, 404, 409 |
| PUT | /api/cart/items/{productId} | Change the quantity of a product | 200, 400, 401, 404, 409 |
| DELETE | /api/cart/items/{productId} | Remove a product | 200, 401, 404 |
| DELETE | /api/cart | Empty the cart | 204, 401 |

Body of `POST /api/cart/items`: `{ "productId": 1, "quantity": 2 }`. For `PUT`, only `{ "quantity": 5 }`.
The quantity goes from 1 to 100 per product, without going over the stock of the product (**409** otherwise). Each answer returns the whole cart:

```json
{
  "items": [
    { "productId": 1, "productName": "iPhone 15", "unitPrice": 999.99, "quantity": 2, "subtotal": 1999.98 }
  ],
  "totalQuantity": 2,
  "total": 1999.98
}
```

The cart always shows the current price of the product. If an ADMIN deletes a product, it disappears from the carts.

The answer also holds `productsUpToDate`: usually `true`. If product-service is unavailable, the cart is still shown (**200**) with the last known names and prices and `productsUpToDate: false`; a line whose product was never seen keeps its quantity, without name nor price, and `total` is `null`. Adding a product or changing a quantity then answers **503**: the stock must be current.

## Orders

Placing an order turns the cart of the logged-in user into a `PENDING` order, then empties the cart. A user can only see their own orders.
A `PENDING` order becomes `PAID` once paid, or `CANCELLED` when the user cancels it or when it stays unpaid for 30 minutes; `PAID` and `CANCELLED` are final.

| Method | URL | Description | Codes |
|---|---|---|---|
| POST | /api/orders | Place an order with the content of my cart (no body) | 201, 400, 401, 409 |
| GET | /api/orders | History of my orders (paged) | 200, 401 |
| GET | /api/orders/{id} | One of my orders | 200, 401, 404 |
| POST | /api/orders/{id}/cancel | Cancel one of my unpaid orders (no body) | 200, 401, 404, 409, 503 |

`GET /api/orders` only returns my orders, most recent first, 10 per page (`?page=0&size=10`, `sort` can be changed as for products). Each item of `content` has the same format as an order below.

`POST` returns **400** if the cart is empty, **409** if a product does not have enough stock left, and **201** with the header `Location: /api/orders/{id}` otherwise.
The order takes the units out of the stock. The stock is checked again at that moment, since it may have dropped since the product was added to the cart: if a single product is short, nothing changes (neither the stock nor the cart).
Another user's order returns **404**, like an order that does not exist.

```json
{
  "id": 1,
  "status": "PENDING",
  "items": [
    { "productId": 1, "productName": "iPhone 15", "unitPrice": 999.99, "quantity": 2, "subtotal": 1999.98 }
  ],
  "totalQuantity": 2,
  "total": 1999.98,
  "createdAt": "2026-10-27T10:00:00Z"
}
```

The name and price are copied when the order is placed: changing or deleting the product later does not change the order (`productId` is kept). A deleted product disappears from the cart and is not ordered.
Two orders placed at the same moment are handled one after the other: the products are locked (`SELECT ... FOR UPDATE` in product-service) while the stock is taken. The second one sees the stock left by the first: two customers cannot take the same last unit (**409** for the second). A double click on "Order" creates a single order: the cart is locked while the order is saved, and the second request finds it already empty (**400**, or **409** when the first one took the last units). A cart changed while its order is being placed (another tab) is not ordered: **409**, the cart is kept and the units go back. **503** if product-service does not answer: nothing changes.

### Cancelling an order

`POST /api/orders/{id}/cancel` sets one of my `PENDING` orders to `CANCELLED` and gives its units back to product-service; the answer is the order, **200**. The order stays in the history with its lines and total.
**409** if it is already `PAID` or `CANCELLED` (a second cancellation never gives the stock back twice), **404** for another user's order. **503** if product-service cannot take the stock back: the order stays `PENDING`, with its stock, and can be cancelled again later.
A cancellation and a payment of the same order go one after the other (row lock on the order): the second one gets a **409**.

An order nobody pays is cancelled by order-service itself, the same way, once it is older than `ORDER_PENDING_TIMEOUT` (30 minutes by default). A job looks for them every minute (`ORDER_EXPIRY_CHECK_INTERVAL`), at most 100 per run; while product-service is down they stay `PENDING` and are tried again on the next run.

## Payments

Served by payment-service (Swagger UI on `http://localhost:8084/swagger-ui.html`). Paying one of my `PENDING` orders charges its total; an accepted payment sets it to `PAID`. The payment is **simulated**: no bank is called.

| Method | URL | Description | Codes |
|---|---|---|---|
| POST | /api/payments | Pay one of my orders | 201, 400, 401, 404, 409 |
| GET | /api/payments | History of my payments, declined ones included (paged) | 200, 401 |
| GET | /api/payments/{id} | One of my payments | 200, 401, 404 |

Body of `POST`: `{ "orderId": 1, "cardNumber": "4242424242424242" }` (16 digits). The amount is not sent: it is the total saved with the order.

| Card | Result |
|---|---|
| Ends with `0002` (e.g. `4000000000000002`) | **201**, `status: DECLINED`: the order stays `PENDING`, another attempt is possible |
| Any other card | **201**, `status: SUCCEEDED`: the order becomes `PAID` |

```json
{ "id": 1, "orderId": 1, "amount": 1999.98, "status": "SUCCEEDED", "cardLast4": "4242", "createdAt": "2026-11-03T10:00:00Z" }
```

Only the last 4 digits of the card are kept. An order already `PAID` or `CANCELLED` returns **409**, another user's order **404**.
Payments of the same order go one after the other (PostgreSQL lock `pg_advisory_xact_lock` on the order id): a double click on "Pay" charges only once, the second request finds the order already `PAID` (**409**). **503** if order-service does not answer: nothing is charged.

## HR

The HR module (hr-service). A shop account (`USER`) and the platform `ADMIN` get **403** on every `/api/hr/**` URL.
An employee's record carries the email of their account: `/me` finds it from the token (**404** if there is none).

| Method | URL | Description | Role | Codes |
|---|---|---|---|---|
| GET | /api/hr/departments | Every department, sorted by name | any HR role | 200 |
| GET | /api/hr/departments/{id} | One department | any HR role | 200, 404 |
| POST, PUT | /api/hr/departments, /{id} | Create or edit: `code` (unique, stored in upper case), `name` (unique), `description` | `HR_ADMIN` | 201/200, 400, 404, 409 |
| DELETE | /api/hr/departments/{id} | Only without positions | `HR_ADMIN` | 204, 404, 409 |
| GET | /api/hr/positions?departmentId= | Positions, sorted by title | any HR role | 200 |
| GET | /api/hr/positions/{id} | One position | any HR role | 200, 404 |
| POST, PUT | /api/hr/positions, /{id} | `title` (unique in its department), `description`, `departmentId`. Moving a position moves its employees | `HR_ADMIN` | 201/200, 400, 404, 409 |
| DELETE | /api/hr/positions/{id} | Only if no employee holds it, even one who left | `HR_ADMIN` | 204, 404, 409 |
| GET | /api/hr/employees | Paged search: `departmentId`, `status`, `search` (first name, last name or number), `page`, `size`, `sort` | `MANAGER`, `HR_ADMIN` | 200, 400, 404 |
| GET | /api/hr/employees/me | The caller's own record | any HR role | 200, 404 |
| GET | /api/hr/employees/{id} | One record | `MANAGER`, `HR_ADMIN` | 200, 404 |
| POST, PUT | /api/hr/employees, /{id} | Create or edit a record (below). A creation makes the onboarding checklist and publishes `employee.created` | `HR_ADMIN` | 201/200, 400, 404, 409 |
| POST | /api/hr/employees/{id}/termination | `{ "terminationDate": "2026-12-31" }`: the employee leaves, their offboarding checklist is made and `employee.terminated` published | `HR_ADMIN` | 200, 400, 404, 409 |
| GET | /api/hr/employees/me/contracts | The caller's contracts, most recent first | any HR role | 200, 404 |
| GET | /api/hr/employees/{id}/contracts | An employee's contracts, most recent first | `HR_ADMIN` | 200, 404 |
| POST | /api/hr/employees/{id}/contracts | Add a contract (below) | `HR_ADMIN` | 201, 400, 404, 409 |
| GET | /api/hr/contracts/{id} | One contract | `HR_ADMIN` | 200, 404 |
| POST | /api/hr/contracts/{id}/end | `{ "endDate": "2025-03-31" }`: end it earlier | `HR_ADMIN` | 200, 400, 404, 409 |
| GET | /api/hr/leave-types | Kinds of leave, sorted by name | any HR role | 200 |
| GET | /api/hr/leave-types/{id} | One kind of leave | any HR role | 200, 404 |
| POST, PUT | /api/hr/leave-types, /{id} | `code` (unique, upper case), `name` (unique), `annualDays` (1-366, or none: not counted) | `HR_ADMIN` | 201/200, 400, 404, 409 |
| POST | /api/hr/leave-requests | Ask for a leave, for the caller (below) | any HR role | 201, 400, 404, 409 |
| GET | /api/hr/employees/me/leave-requests | The caller's requests, paged: `status`, `page`, `size`, `sort` (default `startDate,desc`) | any HR role | 200, 400, 404 |
| GET | /api/hr/leave-requests | Requests to review, paged: `employeeId`, `status`, `page`, `size`, `sort`. A `MANAGER` gets their direct reports' ones | `MANAGER`, `HR_ADMIN` | 200, 400, 404 |
| GET | /api/hr/leave-requests/{id} | One request: its employee, their direct manager, `HR_ADMIN` | any HR role | 200, 404 |
| POST | /api/hr/leave-requests/{id}/approve | `{ "comment": "..." }` or no body: the days leave the balance, `leave.approved` is published | direct manager, `HR_ADMIN` | 200, 403, 404, 409 |
| POST | /api/hr/leave-requests/{id}/reject | `{ "comment": "..." }`, required | direct manager, `HR_ADMIN` | 200, 400, 403, 404, 409 |
| POST | /api/hr/leave-requests/{id}/cancel | Withdraw a request; an approved one gives its days back | the employee, `HR_ADMIN` | 200, 403, 404, 409 |
| GET | /api/hr/employees/me/leave-balances?year= | The caller's balances, the current year by default | any HR role | 200, 404 |
| GET | /api/hr/employees/{id}/leave-balances?year= | An employee's balances | `MANAGER` (own team), `HR_ADMIN` | 200, 404 |
| POST | /api/hr/attendance/check-in | The caller arrives (below) | any HR role | 201, 404, 409 |
| POST | /api/hr/attendance/check-out | The caller leaves: time worked and overtime of the day | any HR role | 200, 404, 409 |
| GET | /api/hr/employees/me/attendance?from=&to= | The caller's days, oldest first: from the 1st of the month to today by default, 366 days at most | any HR role | 200, 400, 404 |
| GET | /api/hr/employees/{id}/attendance?from=&to= | An employee's days | `MANAGER` (own team), `HR_ADMIN` | 200, 400, 404 |
| GET | /api/hr/employees/me/attendance/summary?month=2026-12 | The caller's month, the current one by default | any HR role | 200, 400, 404 |
| GET | /api/hr/employees/{id}/attendance/summary?month= | An employee's month | `MANAGER` (own team), `HR_ADMIN` | 200, 400, 404 |
| GET | /api/hr/employees/{id}/availability?date= | Whether the employee is there that day, today by default | `MANAGER` (own team), `HR_ADMIN` | 200, 400, 404 |
| POST | /api/hr/payroll/{employeeId}/{year}/{month} | Generate the payslip of a month (below) | `HR_ADMIN` | 201, 400, 404, 409 |
| GET | /api/hr/payroll/{employeeId}/{year}/{month} | One payslip | the employee, `HR_ADMIN` | 200, 400, 404 |
| GET | /api/hr/payroll/{employeeId}/{year}/{month}/pdf | The same as a PDF (`bulletin-E-0042-2026-12.pdf`) | the employee, `HR_ADMIN` | 200, 400, 404 |
| GET | /api/hr/employees/me/payslips | The caller's payslips, most recent first | any HR role | 200, 404 |
| GET | /api/hr/employees/{id}/payslips | An employee's payslips | `HR_ADMIN` | 200, 404 |
| GET | /api/hr/employees/me/tasks?type= | The caller's onboarding and offboarding tasks (below) | any HR role | 200, 400, 404 |
| GET | /api/hr/employees/{id}/tasks?type= | An employee's tasks, `ONBOARDING` or `OFFBOARDING` only with `type` | `MANAGER` (themselves, own team), `HR_ADMIN` | 200, 400, 404 |
| PATCH | /api/hr/employees/{id}/tasks/{taskId} | `{ "done": true }` ticks a task, `false` unticks it | direct manager, `HR_ADMIN` | 200, 400, 403, 404 |

**Employees.** Request body:

```json
{ "employeeNumber": "E-0042", "firstName": "Amina", "lastName": "Benali", "email": "amina.benali@example.com",
  "phone": "+212 6 12 34 56 78", "hireDate": "2024-09-01", "positionId": 3, "managerId": 7, "dependents": 2 }
```

The number and the email (whatever its case) are unique (**409**). The department is the position's. The manager must
be an active employee (**409**), not the employee themselves (**400**), nor someone they manage, directly or not
(**409**: no loop in the organization). A new employee is `ACTIVE`. A `MANAGER` only lists and reads their own record
and those of their direct reports: any other one is a **404**, as if it did not exist. `sort` takes `employeeNumber`,
`firstName`, `lastName`, `email`, `hireDate`, `status`, `terminationDate` or `createdAt` (default
`lastName,firstName`), anything else is a **400**.
`dependents` (spouse, children; 0 to 20, 0 when left out, also on a `PUT`) lowers the employee's income tax.

An employee is never deleted: they leave. Their status becomes `TERMINATED` with the date, their contracts running past
it end on it, and their record can no longer be edited (**409**). Refused (**409**) while they still manage active
employees, or if a contract only starts after the date.

**Contracts.** Request body:

```json
{ "type": "FIXED_TERM", "startDate": "2024-09-01", "endDate": "2025-08-31",
  "grossMonthlySalary": 3200.00, "weeklyHours": 35 }
```

`type` is `PERMANENT` (CDI, no `endDate`), `FIXED_TERM` (CDD), `INTERNSHIP` or `APPRENTICESHIP` (all three with an
`endDate`); **400** otherwise, or before the hire date. Two contracts of one employee never share a day (**409**,
naming the other contract): the employee's row is locked while a contract is checked and saved, so two sent at the
same moment cannot both pass. A contract is only shortened (`/end`, **409** if the date is later than its end);
running it longer is a new contract. Salaries are only shown to `HR_ADMIN` and to the employee themselves.

**Leaves.** Request body:

```json
{ "leaveTypeId": 1, "startDate": "2026-12-28", "endDate": "2027-01-05", "reason": "Vacances en famille" }
```

Only the working days count: neither the week-end nor a public holiday of the calendar in `hr.calendar`
(`application.yml`), whose religious dates are estimates to check every year. The days are split per calendar year
(`daysByYear`, here `{"2026": 4, "2027": 2}`): each year takes from its own balance. A request is refused with
**400** if it ends before it starts, starts before the hire date or holds no working day, and with **409** if it shares
a day with another pending or approved request of the employee, or if a year has not enough days left. What is left is
the type's `annualDays`, minus what approved requests took, minus what pending ones would take. A type without
`annualDays` (sick leave, unpaid leave) is never counted. The employee's row is locked while a request is checked,
approved or cancelled, so two requests sent at once cannot both take the last days.

A pending request is approved or rejected by the employee's direct manager or by `HR_ADMIN`; nobody decides on their
own request (**403**), and anyone else gets a **404**. An approval takes the days from the balances again (**409** if
one has run short meanwhile) and publishes `leave.approved` through the outbox: notification-service emails the
employee. A rejection needs a comment. The employee, or `HR_ADMIN`, cancels a pending request at any time and an
approved one before its first day (Casablanca time); its days go back to the balances. Their manager cannot (**403**).
A decided or cancelled request does not change any more (**409**).

A balance (`/leave-balances`) gives, for each type with `annualDays`, `totalDays`, `usedDays`, `pendingDays` and
`availableDays` for one year. Until the first approval of the year it shows the type's full allowance: a later change
of `annualDays` applies to the balances opened after it.

**Attendance.** Each employee checks in when they arrive and out when they leave, once a day, on the day of
Casablanca. The rules are in `hr.attendance` (`application.yml`), a starting point to check against the company's
hours: the day starts at 09:00, a check-in up to 10 minutes later is on time and beyond it the lateness counts from
09:00 (09:25 is `LATE`, 25 minutes). A week-end day or a holiday is never late. The check-out counts the time worked,
less an hour of lunch break on a day longer than 6 hours (only the minutes past 6 hours, up to the hour), and the
overtime: what passes 8 hours on a working day, every minute on a day off. A check-in is refused (**409**) twice a day,
on a day of an approved leave, before the hire date or after the employee left; a check-out without a check-in that
day, or twice. A day must be closed before midnight: night shifts are not handled.

A day of the history is `PRESENT` or `LATE` with its times when the employee checked in, even on a day off or of
leave; `ON_LEAVE` on a working day of an approved leave; `ABSENT` on a past working day without either. Week-ends,
holidays and today before a check-in are left out, as are the days before the hire date and after the employee left.
These two statuses are worked out on reading: a leave approved afterwards turns an absence into a day of leave.

The summary of a month gives `workingDays` (the whole month, while the employee is in the company), `presentDays`,
`lateDays`, `absentDays`, `leaveDays`, and in minutes `lateMinutes`, `workedMinutes` and `overtimeMinutes`, up to
today. A past day checked in but never out counts in `missingCheckOuts`, not in the time worked.

`availability` tells whether the employee is there on a day, today by default (**400** in the future): `available` is
true only when they checked in that day and, for today, have not left. `reason` says why: `PRESENT`, `CHECKED_OUT`,
`NOT_CHECKED_IN`, `ON_LEAVE`, `ABSENT`, `DAY_OFF` or `NOT_EMPLOYED`. It is meant for order-service, which is not wired
to it yet.

**Payroll.** A simplified Moroccan payslip, in dirhams. Every rate, cap and bracket is in `hr.payroll`
(`application.yml`), taken from public sources and **to check against the regulations in force** before any real use;
missing or inconsistent values stop the startup. From the gross monthly salary of the contract running that month
(the latest one if two share it):

| Line | Calculation (values of `application.yml`) |
|---|---|
| CNSS, employee | 4.48 % of the gross up to 6 000 |
| CNSS, employer | 8.98 % of the gross up to 6 000, plus 6.40 % (family allowances) and 1.60 % (vocational training tax) of the whole gross |
| AMO | 2.26 % of the gross (employee), 4.11 % (employer) |
| Professional expenses | 35 % of the gross while it stays under 78 000 a year, 25 % above, at most 35 000 a year |
| Net taxable income | gross - professional expenses - CNSS and AMO of the employee |
| Income tax (IR) | net taxable × 12 through the yearly scale (0 % to 40 000, 10 %, 20 %, 30 %, 34 % from 100 000, 37 % above 180 000), less 500 a year per dependent (6 at most), divided by 12 |
| Net salary | gross - CNSS - AMO - IR of the employee |

In its bracket the tax is the whole income times the bracket's rate less the bracket's deduction (4 000, 10 000,
18 000, 22 000, 27 400): hr-service works the deductions out from the thresholds and rates, so the two can never
disagree. Amounts are rounded to the centime. A payslip is generated once per employee and month (**409** the second
time, or without a contract that month), never for a month to come (**400**); its amounts stay as calculated even if
the rates or the salary change afterwards. It publishes `payroll.generated` through the outbox, without any amount:
notification-service emails the employee that their payslip is ready. Only `HR_ADMIN` and the employee read a payslip,
not even their manager (**404**). Not handled: proration of a month started or left halfway, overtime pay, seniority
bonus, unpaid leave, other allowances.

**Onboarding and offboarding.** Creating an employee makes their onboarding checklist, and their termination makes
their offboarding checklist, in the same transaction: the tasks of `hr.onboarding` (`application.yml`), each due
`due-in-days` calendar days after the hire date or the termination date (before it when negative). A missing list or
a task without a label or a due date stops the startup; an empty list (`[]`) means no checklist of that type. A change
of the configuration only applies to the checklists made afterwards. A task reads:

```json
{ "id": 12, "employeeId": 4, "type": "OFFBOARDING", "label": "Récupérer le matériel et le badge",
  "dueDate": "2026-12-31", "done": true, "doneAt": "2026-12-31T16:02:11Z", "doneBy": "manager@example.com" }
```

The onboarding tasks come first, each checklist in the order of the configuration. `HR_ADMIN` and the direct manager
tick them (`doneBy` is the first one who did) and untick them; the employee reads theirs but does not tick them, nor
does a `MANAGER` tick their own (**403**). A manager outside the employee's team gets a **404**. A task is never
deleted, and the onboarding tasks left undone stay as they are when the employee leaves.

Both changes publish an event through the outbox, with what the readers need to know who the employee is (no salary,
phone nor dependents). notification-service sends a welcome email and, on the departure, the last day;
hr-sync-service creates a new hire in SAP SuccessFactors:

| Event | Payload |
|---|---|
| `employee.created` | `eventVersion`, `employeeId`, `employeeNumber`, `employeeEmail`, `employeeFirstName`, `employeeLastName`, `hireDate`, `positionId`, `positionTitle`, `departmentId`, `departmentCode`, `departmentName`, `managerId` and `managerEmployeeNumber` (null at the top) |
| `employee.terminated` | `eventVersion`, `employeeId`, `employeeNumber`, `employeeEmail`, `employeeFirstName`, `employeeLastName`, `terminationDate` |

`eventVersion` is 1. A field may be added without changing it; renaming or removing a field, or changing what it
means, makes version 2. A reader checks it: notification-service sends an event of a version it does not know to its
dead letter queue rather than a wrong email.

## HR sync

hr-sync-service: the synchronization with SAP SuccessFactors, described in [sap-integration.md](sap-integration.md).
`HR_ADMIN` only: any other role gets **403**.

| Method | URL | Description | Codes |
|---|---|---|---|
| POST | /api/sync/import | Starts an import of the employees of SAP, in the background. The answer is its log line, `RUNNING`, also in `Location` | 202, 409 (an import is running) |
| GET | /api/sync/logs | The synchronizations, most recent first: `direction` (`SAP_TO_HR`, `HR_TO_SAP`), `status` (`RUNNING`, `SUCCESS`, `PARTIAL`, `FAILED`), `page`, `size` (20), `sort` | 200, 400 |
| GET | /api/sync/logs/{id} | One synchronization, with each employee that failed and why | 200, 404 |

A line counts what happened to each employee read: `created`, `updated`, `unchanged`, `terminated`, `skipped`,
`failed`. `trigger` is `SCHEDULED` (the night import), `MANUAL` (`triggeredBy`: the email of the `HR_ADMIN`) or
`EVENT` (a new hire of hr-service, `triggeredBy`: their number). `PARTIAL`: some employees failed; `FAILED`: SAP or
hr-service could not be reached, `message` says which.

```json
{ "id": 7, "direction": "SAP_TO_HR", "trigger": "MANUAL", "triggeredBy": "hr.admin@example.com",
  "status": "PARTIAL", "startedAt": "2026-12-11T09:14:02Z", "finishedAt": "2026-12-11T09:14:05Z",
  "read": 6, "created": 4, "updated": 0, "unchanged": 0, "terminated": 0, "skipped": 1, "failed": 1,
  "message": null,
  "errors": [ { "employeeNumber": "E1006", "message": "Employee E1006 has no email (User.email) in SAP" } ] }
```

hr-sync-service writes to hr-service through `PUT /internal/employees/{employeeNumber}` (`SERVICE` token, not routed
by the gateway): creates or updates the employee of that number and answers `CREATED`, `UPDATED`, `UNCHANGED`,
`TERMINATED` or `SKIPPED`.

## Errors

Every error has the same JSON format, whether it comes from a service, from Spring MVC or from Spring Security. The messages themselves are in French, as returned by the API:

```json
{
  "status": 400,
  "error": "Validation failed",
  "message": "Un ou plusieurs champs sont invalides",
  "path": "/api/products",
  "errors": [
    { "field": "price", "message": "Le prix doit être supérieur à 0" }
  ]
}
```

`errors` lists the invalid fields of a `@Valid` body; it is empty for the other errors.

| Code | When |
|---|---|
| 400 | Invalid field, malformed JSON, wrong type in the URL (`/api/products/abc`), missing required parameter, unknown sort (`?sort=foo`), business rule (empty cart...) |
| 401 / 403 | Missing or invalid token / role not allowed |
| 404 | Resource not found or unknown URL |
| 405 | Method not supported (`Allow` header with the possible methods) |
| 409 | Conflict: name already taken, not enough stock, database constraint |
| 415 | `Content-Type` not supported (JSON is expected) |
| 429 | Too many `register` / `login` requests from the same IP address (gateway) |
| 500 | Unexpected error |
| 503 | Called service stopped, not registered in Eureka, failing, too slow, or its circuit breaker open. Except `GET /api/cart`: **200** with `productsUpToDate: false` |
| 504 | The gateway did not get the answer of the service within 15 s |

Internal details (SQL message, stack trace) are never sent to the client: they go to the application logs.

## Health (Actuator)

| Method | URL | Access | Description | Code |
|---|---|---|---|---|
| GET | `/actuator/health` | Public | Overall status: `{"status":"UP"}`; with an ADMIN token, the details of each component (`db`, `diskSpace`...) | 200 / 503 |
| GET | `/actuator/health/liveness` | Public | The process is running. **Never** checks the database: a PostgreSQL outage must not restart the application | 200 / 503 |
| GET | `/actuator/health/readiness` | Public | The application can serve requests: checks the database | 200 / 503 |
| GET | `/actuator/info` | Public | Name, version and date of the build, Java version | 200 |
| GET | `/actuator/metrics` | ADMIN | Names of the metrics (HTTP requests, JVM, connection pool...) | 200 / 401 / 403 |
| GET | `/actuator/metrics/{name}` | ADMIN | Value of a metric, filtered by tag: `?tag=status:200` | 200 / 401 / 403 / 404 |
| GET | `/actuator/flyway` | ADMIN | Migrations of the database: version, description, state and date each script ran | 200 / 401 / 403 |
| GET | `/actuator/prometheus` | Scraper account | Every metric in the Prometheus text format, read by the [Prometheus](observability.md#metrics-prometheus) container with HTTP Basic (`METRICS_USERNAME` / `METRICS_PASSWORD`) | 200 / 401 |

Only `health`, `info`, `metrics`, `flyway` and `prometheus` are exposed over HTTP: `env`, `beans`, `heapdump`... stay closed (**404**, even for an ADMIN). Any `/actuator/**` URL other than `health`, `info` and `prometheus` needs the ADMIN role (**401** without a token, **403** with a USER token). `/actuator/prometheus` is the other way round: only the scraper account opens it, a token never does (**401**, even an ADMIN one), and that account opens nothing else.

`/actuator/flyway` exists on the four services that own a database. It tells which version of the schema a running instance has, without opening `psql`:

```bash
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8083/actuator/flyway \
  | jq '.contexts[].flywayBeans.flyway.migrations[] | {version, description, state}'
```

The Docker image has a `HEALTHCHECK` on the readiness probe: `docker ps` shows `healthy` when the application answers and sees the database, `unhealthy` if PostgreSQL goes down.

### Metrics

The four services publish their metrics with Micrometer, on `/actuator/metrics`, for an ADMIN token. Each metric carries the `application` tag (`order-service`, `payment-service`...): once the metrics of every service are gathered in one place, the origin of each one is known.

| Metric | Where | What it measures |
|---|---|---|
| `http.server.requests` | Everywhere | Requests received: count and duration, per URL, method and status |
| `jvm.memory.used`, `jvm.threads.live`, `process.cpu.usage`... | Everywhere | Memory, threads and CPU of the JVM |
| `hikaricp.connections.active`, `hikaricp.connections.pending` | Everywhere | PostgreSQL connections in use, and requests waiting for a free connection |
| `resilience4j.circuitbreaker.state`, `resilience4j.retry.calls` | order-service, payment-service | State of the circuit breaker (`state` tag) and calls retried or not, for each Feign client |
| `orders.placed` | order-service | Orders placed: stock reserved and order saved |
| `orders.cancelled` | order-service | Orders cancelled and their stock given back, with the `reason` tag (`customer` / `expired`) |
| `cart.fallback` | order-service | Carts shown with the last known products because product-service was unavailable |
| `payments` | payment-service | Payments saved, with the `status` tag (`succeeded` / `declined`) |

The business counters exist from start-up, at 0: a missing counter would mean "not measured", not "nothing happened".

`http.server.requests` (and `http.client.requests`, the Feign calls) only count the traffic of the shop: the `/actuator` requests (health checks of Docker and Eureka, scrapes of Prometheus) and the calls of the Eureka client are left out. Both publish histogram buckets, from which Prometheus computes the latency percentiles of the [Grafana dashboard](observability.md#dashboards-grafana).

```bash
# With an ADMIN token (POST /api/auth/login):
curl -H "Authorization: Bearer $TOKEN" http://localhost:8083/actuator/metrics/orders.placed
curl -H "Authorization: Bearer $TOKEN" "http://localhost:8084/actuator/metrics/payments?tag=status:declined"
```

The gateway counts what it answers itself, which no service sees: `spring.cloud.gateway.requests`, by route (`routeId`) and status (`httpStatusCode`), with its **429** (rate limit), **503** (service down) and **504** (service too slow). It checks no token, so it has no `/actuator/metrics`, only `/actuator/prometheus` for the scraper account; from the internet, Caddy answers **404** to it. Eureka exposes no metrics.

The gateway does not route `/actuator/**`: from `:8090`, the metrics of the services stay out of reach.
