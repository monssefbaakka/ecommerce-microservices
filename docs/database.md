# Database schema

One PostgreSQL server, one database per service, each owned by the role of its service (`auth_service`,
`product_service`, `order_service`, `payment_service`, `notification_service`, `hr_service`, `hr_sync_service`). A role can only connect to its own database: no service can
read another one's tables. The superuser (`ecommerce`) is used by no service. There is no foreign key between two databases: a row keeps the `user_email`, `product_id` or `order_id` it refers to, and the owner
is asked over HTTP when the current value matters (price, stock, order status).

```mermaid
erDiagram
    USERS {
        bigint id PK
        varchar email UK
        varchar password "BCrypt hash"
        varchar role "USER, ADMIN, EMPLOYEE, MANAGER or HR_ADMIN"
        timestamp created_at
    }
```

`auth_db`, owned by auth-service.

```mermaid
erDiagram
    CATEGORIES ||--o{ PRODUCTS : contains
    CATEGORIES {
        bigint id PK
        varchar name UK
        varchar description
    }
    PRODUCTS {
        bigint id PK
        varchar name
        varchar description
        numeric price
        int stock "never below 0"
        bigint category_id FK
        timestamp created_at
    }
```

`product_db`, owned by product-service. The stock is taken and given back through `/internal/stock/**`, under a
row lock (`SELECT ... FOR UPDATE`). A change by an ADMIN (product or stock adjustment) takes the same lock: it
cannot write back a stock read before an order.

```mermaid
erDiagram
    CARTS ||--o{ CART_ITEMS : contains
    ORDERS ||--|{ ORDER_ITEMS : contains
    CARTS {
        bigint id PK
        varchar user_email UK
    }
    CART_ITEMS {
        bigint id PK
        bigint cart_id FK
        bigint product_id "product_db, no FK"
        int quantity
    }
    ORDERS {
        bigint id PK
        varchar user_email
        varchar status "PENDING, PAID, CANCELLED"
        numeric total
        timestamp created_at
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint product_id "product_db, no FK"
        varchar product_name "copied at purchase time"
        numeric unit_price "copied at purchase time"
        int quantity
    }
```

`order_db`, owned by order-service.

```mermaid
erDiagram
    PAYMENTS {
        bigint id PK
        bigint order_id "order_db, no FK"
        varchar user_email
        numeric amount
        varchar status "SUCCEEDED or DECLINED"
        varchar card_last4
        timestamp created_at
    }
```

`payment_db`, owned by payment-service.

An order keeps a copy of the name and price of each product at purchase time: it does not change if the product
is updated or deleted later. `payments` keeps each payment attempt (accepted or declined); an accepted one sets
`orders.status` to `PAID` through order-service.

```mermaid
erDiagram
    DEPARTMENTS ||--o{ POSITIONS : has
    POSITIONS ||--o{ EMPLOYEES : holds
    EMPLOYEES |o--o{ EMPLOYEES : manages
    EMPLOYEES ||--o{ CONTRACTS : signs
    EMPLOYEES ||--o{ LEAVE_REQUESTS : asks
    EMPLOYEES ||--o{ LEAVE_BALANCES : has
    LEAVE_TYPES ||--o{ LEAVE_REQUESTS : "is the kind of"
    LEAVE_TYPES ||--o{ LEAVE_BALANCES : "is counted in"
    LEAVE_REQUESTS ||--|{ LEAVE_REQUEST_DAYS : "splits per year"
    EMPLOYEES ||--o{ ATTENDANCES : "checks in"
    EMPLOYEES ||--o{ PAYSLIPS : "is paid by"
    CONTRACTS ||--o{ PAYSLIPS : "gives the salary of"
    EMPLOYEES ||--o{ ONBOARDING_TASKS : "has to do"
    DEPARTMENTS {
        bigint id PK
        varchar code UK "upper case"
        varchar name UK "whatever its case"
        varchar description
        timestamp created_at
    }
    POSITIONS {
        bigint id PK
        varchar title "unique in its department"
        varchar description
        bigint department_id FK
        timestamp created_at
    }
    EMPLOYEES {
        bigint id PK
        varchar employee_number UK
        varchar first_name
        varchar last_name
        varchar email UK "of their auth_db account"
        varchar phone
        date hire_date
        varchar status "ACTIVE or TERMINATED"
        date termination_date "exactly when TERMINATED"
        bigint position_id FK
        bigint manager_id FK "another employee"
        int dependents "0 to 20"
        timestamp created_at
        timestamp updated_at
    }
    CONTRACTS {
        bigint id PK
        bigint employee_id FK
        varchar type "PERMANENT, FIXED_TERM, INTERNSHIP, APPRENTICESHIP"
        date start_date
        date end_date "always set but for a running PERMANENT"
        numeric gross_monthly_salary
        numeric weekly_hours "up to 48"
        timestamp created_at
    }
    LEAVE_TYPES {
        bigint id PK
        varchar code UK "upper case"
        varchar name UK "whatever its case"
        int annual_days "1 to 366, NULL: not counted"
        timestamp created_at
    }
    LEAVE_BALANCES {
        bigint id PK
        bigint employee_id FK
        bigint leave_type_id FK
        int year "unique with the employee and the type"
        int total_days
        int used_days "0 to total_days"
        timestamp created_at
        timestamp updated_at
    }
    LEAVE_REQUESTS {
        bigint id PK
        bigint employee_id FK
        bigint leave_type_id FK
        date start_date
        date end_date "not before start_date"
        int days_count "working days, more than 0"
        varchar status "PENDING, APPROVED, REJECTED, CANCELLED"
        varchar reason
        varchar reviewed_by "set on APPROVED and REJECTED"
        timestamp reviewed_at
        varchar review_comment
        timestamp created_at
        timestamp updated_at
    }
    LEAVE_REQUEST_DAYS {
        bigint leave_request_id PK, FK
        int year PK
        int days "more than 0"
    }
    ATTENDANCES {
        bigint id PK
        bigint employee_id FK
        date work_date "unique with the employee"
        timestamp check_in
        timestamp check_out "not before check_in"
        varchar status "PRESENT or LATE"
        int late_minutes "more than 0 exactly when LATE"
        int worked_minutes "set exactly with check_out"
        int overtime_minutes "0 to worked_minutes"
        timestamp created_at
        timestamp updated_at
    }
    PAYSLIPS {
        bigint id PK
        bigint employee_id FK
        bigint contract_id FK
        int year "unique with the employee and the month"
        int month "1 to 12"
        int dependents
        numeric gross_salary
        numeric cnss_employee
        numeric cnss_employer
        numeric amo_employee
        numeric amo_employer
        numeric professional_expenses
        numeric taxable_income
        numeric family_deduction
        numeric income_tax
        numeric net_salary "gross - CNSS - AMO - IR"
        varchar generated_by
        timestamp created_at
    }
    ONBOARDING_TASKS {
        bigint id PK
        bigint employee_id FK
        varchar type "ONBOARDING or OFFBOARDING"
        int sort_order "unique with the employee and the type"
        varchar label
        date due_date
        boolean done
        timestamp done_at "set exactly while done"
        varchar done_by "set exactly while done"
        timestamp created_at
        timestamp updated_at
    }
    OUTBOX_EVENTS {
        bigint seq PK
        uuid id UK
        varchar type "routing key, e.g. leave.approved"
        text payload
        int attempts
        timestamp published_at
    }
```

`hr_db`, owned by hr-service. `employees.email` links a record to an account of `auth_db` without a foreign key: it is
the subject of the caller's token. Nothing is deleted once an employee exists: they leave (`TERMINATED`), their
contracts are ended. Two contracts of one employee never overlap: hr-service checks it with the employee's row locked
(`SELECT ... FOR UPDATE`), which a `CHECK` cannot do. The same lock covers the leave requests and balances of the
employee: a balance never takes more days than it has (`CHECK`), and two requests sent at once cannot both take the
last ones. A balance row is only written by the first approval of its year, with the type's `annual_days`.
`leave_request_days` keeps the working days of a request per year as counted when it was made, which the approval
takes and a cancellation gives back, even if the holidays change in the meantime. `outbox_events` is the outbox
of `leave.approved`, as in order_db and payment_db; `V6` also inserts the usual leave types.
`attendances` only holds the days an employee checked in, one per day: the absences and the days of leave are worked
out from the calendar and the approved leaves when the days are read, so an approval never leaves a stale row behind.
Its lateness, time worked and overtime are kept as counted at the check-in and check-out.
`payslips` keeps one payslip per employee and month with every amount as calculated when it was generated, from
the contract it names: a later change of the rates or of the salary does not touch it, and a `CHECK` makes sure the
net is always the gross less what was withheld. `outbox_events` also carries `payroll.generated`.
`onboarding_tasks` holds the onboarding checklist made with the employee and the offboarding one made when they
leave, with the label and the due date copied from the configuration of that moment, in its order (`sort_order`).
A task is ticked and unticked, never deleted; a `CHECK` keeps who ticked it and when set exactly while it is done.
`outbox_events` also carries `employee.created` and `employee.terminated`.

```mermaid
erDiagram
    SYNC_LOG ||--o{ SYNC_LOG_ERRORS : "failed employees"
    SYNC_LOG {
        bigint id PK
        varchar direction "SAP_TO_HR or HR_TO_SAP"
        varchar trigger_type "SCHEDULED, MANUAL or EVENT"
        varchar triggered_by "email of the HR_ADMIN, or employee number"
        varchar status "RUNNING, SUCCESS, PARTIAL or FAILED"
        timestamp started_at
        timestamp finished_at "set exactly once not RUNNING"
        int read_count
        int created_count
        int updated_count
        int unchanged_count
        int terminated_count
        int skipped_count
        int failed_count
        varchar message "why it FAILED"
    }
    SYNC_LOG_ERRORS {
        bigint sync_log_id PK, FK
        int position PK
        varchar employee_number
        varchar message
    }
    PROCESSED_EVENTS {
        uuid event_id PK
        timestamp processed_at
    }
```

`hr_sync_db`, owned by hr-sync-service, which keeps no employee: they are in SAP and in hr-service. `sync_log` has
one line per synchronization with SAP SuccessFactors, an import (`SAP_TO_HR`) or a new hire sent to SAP
(`HR_TO_SAP`), with what happened to the employees it read and, in `sync_log_errors`, each one that failed and why,
in order. A partial unique index on `direction` where `status = 'RUNNING'` and `direction = 'SAP_TO_HR'` allows one
running import at a time, whatever the number of instances: starting a second one breaks it (**409**). An import
left `RUNNING` by an instance that died is set `FAILED` after 2 hours. `processed_events` holds the ids of the
`employee.created` events already handled, as in product_db and order_db. The three services delete the ids older than
30 days (`processed-events.retention`), every hour; the published events leave `outbox_events` after 7.

## Migrations

The tables are created by [Flyway](https://documentation.red-gate.com/flyway), not by Hibernate. Each service that
owns a database has its scripts in `src/main/resources/db/migration`, run in order at startup, before JPA:

| Service | Database | Scripts |
|---|---|---|
| auth-service | `auth_db` | `V1` users, `V2` index on `upper(email)`, `V3` `EMPLOYEE` allowed in `users.role`, `V4` `MANAGER` and `HR_ADMIN` allowed too |
| product-service | `product_db` | `V1` categories, `V2` products, `V3` index on `products.category_id` |
| order-service | `order_db` | `V1` carts, `V2` orders, `V3` indexes on `orders.user_email` and `order_items.order_id`, `V4` partial index on `orders.created_at` for the `PENDING` orders (expiry job) |
| payment-service | `payment_db` | `V1` payments, `V2` index on `payments.user_email` |
| hr-service | `hr_db` | `V1` departments, `V2` positions, `V3` employees, `V4` contracts, `V5` outbox, `V6` leave types (and the usual ones), `V7` leave balances, `V8` leave requests and their days per year, `V9` attendances, `V10` dependents of the employees, `V11` payslips, `V12` onboarding tasks |
| hr-sync-service | `hr_sync_db` | `V1` sync log and its errors, `V2` processed events |

Flyway records each script it ran, with a checksum, in the `flyway_schema_history` table of that database, and
never runs it again. Hibernate only checks the result (`ddl-auto: validate`): if an entity has a column that no
script created, the service stops at startup instead of failing on the first query.

**Changing the schema:** add a new script with the next version, for example `V4__add_product_image_url.sql` in
product-service, next to the entity change. Never edit a script that is already on `main`: it has run on the
server, its checksum would no longer match and the service would refuse to start (the CI
[rejects it](ci.md#migrations-job)). The integration tests run every script on an empty PostgreSQL and validate
the entities against the result, so `./mvnw verify` catches a script that fails or one that was forgotten.

**Databases created before Flyway:** until #115, Hibernate created the tables (`ddl-auto: update`). The first
scripts create exactly the same tables, with the same constraint names. On a database that already has them and
no `flyway_schema_history`, Flyway does not fail: it records the existing schema as the last of those scripts
(`baseline-version`: 1 for auth-service and payment-service, 2 for product-service and order-service) and only
runs the scripts after it, the indexes. `FlywayMigrationIT` in each service loads the DDL that Hibernate used to
run, baselines it, and checks that it ends with the same columns, constraints and indexes as a database migrated
from `V1`. Why Flyway: [ADR 0005](adr/0005-flyway-migrations-instead-of-hibernate-ddl.md).

To see what ran on a database: `SELECT version, description, installed_on, success FROM flyway_schema_history
ORDER BY installed_rank;` in `psql`, or [`/actuator/flyway`](api.md#health-actuator) with an ADMIN token.
