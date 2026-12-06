-- One database and one PostgreSQL role per microservice, on the same server: a service logs in with its own role,
-- owns its own database and cannot even connect to another one ("permission denied for database").
-- "ecommerce", created by the image, is the superuser: for this script, psql and the backups, never for a service.
--
-- Run by the postgres image when its data volume is empty (first start), and by deploy.sh before each deploy.
-- It can run again at any time: what exists is kept, the passwords are set to the current ones, and the tables
-- of a volume created before the roles (all owned by "ecommerce") get their new owner. By hand:
--   docker exec -i ecommerce-postgres psql -X -v ON_ERROR_STOP=1 -U ecommerce -d ecommerce < infra/postgres/init-databases.sql

-- Passwords from the environment of the container (docker-compose.yml)
\getenv auth_password AUTH_DB_PASSWORD
\getenv product_password PRODUCT_DB_PASSWORD
\getenv order_password ORDER_DB_PASSWORD
\getenv payment_password PAYMENT_DB_PASSWORD
\getenv notification_password NOTIFICATION_DB_PASSWORD
-- HR module, not built yet. To create hr_db and its role hr_service: uncomment HR_DB_PASSWORD in
-- docker-compose.yml, read it here into hr_password like the lines above, then add 'hr_service' and
-- 'hr_db' next to notification_service in each list and statement of this file

-- Roles
SELECT format('CREATE ROLE %I', role)
FROM unnest(ARRAY['auth_service', 'product_service', 'order_service', 'payment_service', 'notification_service']) AS role
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = role)
\gexec

ALTER ROLE auth_service    LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'auth_password';
ALTER ROLE product_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'product_password';
ALTER ROLE order_service   LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'order_password';
ALTER ROLE payment_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'payment_password';
ALTER ROLE notification_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD :'notification_password';

-- Databases, each one owned by its role: Flyway creates the tables in it
SELECT format('CREATE DATABASE %I', name)
FROM unnest(ARRAY['auth_db', 'product_db', 'order_db', 'payment_db', 'notification_db']) AS name
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = name)
\gexec

ALTER DATABASE auth_db    OWNER TO auth_service;
ALTER DATABASE product_db OWNER TO product_service;
ALTER DATABASE order_db   OWNER TO order_service;
ALTER DATABASE payment_db OWNER TO payment_service;
ALTER DATABASE notification_db OWNER TO notification_service;

-- PostgreSQL lets every role connect to every database by default (PUBLIC): only the owner can now
REVOKE ALL ON DATABASE auth_db, product_db, order_db, payment_db, notification_db, ecommerce, postgres, template1 FROM PUBLIC;

-- Tables created before the roles. Their identity sequences and indexes follow them
\connect auth_db
SELECT format('ALTER TABLE %I.%I OWNER TO auth_service', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tableowner <> 'auth_service'
\gexec
\connect product_db
SELECT format('ALTER TABLE %I.%I OWNER TO product_service', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tableowner <> 'product_service'
\gexec
\connect order_db
SELECT format('ALTER TABLE %I.%I OWNER TO order_service', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tableowner <> 'order_service'
\gexec
\connect payment_db
SELECT format('ALTER TABLE %I.%I OWNER TO payment_service', schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' AND tableowner <> 'payment_service'
\gexec
