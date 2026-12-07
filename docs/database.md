# Database schema

One PostgreSQL server, one database per service, each owned by the role of its service (`auth_service`,
`product_service`, `order_service`, `payment_service`, `notification_service`, `hr_service`). A role can only connect to its own database: no service can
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
```

`hr_db`, owned by hr-service. `employees.email` links a record to an account of `auth_db` without a foreign key: it is
the subject of the caller's token. Nothing is deleted once an employee exists: they leave (`TERMINATED`), their
contracts are ended. Two contracts of one employee never overlap: hr-service checks it with the employee's row locked
(`SELECT ... FOR UPDATE`), which a `CHECK` cannot do.

## Migrations

The tables are created by [Flyway](https://documentation.red-gate.com/flyway), not by Hibernate. Each service that
owns a database has its scripts in `src/main/resources/db/migration`, run in order at startup, before JPA:

| Service | Database | Scripts |
|---|---|---|
| auth-service | `auth_db` | `V1` users, `V2` index on `upper(email)`, `V3` `EMPLOYEE` allowed in `users.role`, `V4` `MANAGER` and `HR_ADMIN` allowed too |
| product-service | `product_db` | `V1` categories, `V2` products, `V3` index on `products.category_id` |
| order-service | `order_db` | `V1` carts, `V2` orders, `V3` indexes on `orders.user_email` and `order_items.order_id`, `V4` partial index on `orders.created_at` for the `PENDING` orders (expiry job) |
| payment-service | `payment_db` | `V1` payments, `V2` index on `payments.user_email` |
| hr-service | `hr_db` | `V1` departments, `V2` positions, `V3` employees, `V4` contracts |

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
