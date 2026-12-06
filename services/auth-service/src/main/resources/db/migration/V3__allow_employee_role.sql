-- EMPLOYEE joins USER and ADMIN (Role.java). The constraint keeps the name Hibernate gave it,
-- so a baselined database and a new one still end up with the same schema
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN ('USER', 'ADMIN', 'EMPLOYEE'));
