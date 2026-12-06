-- MANAGER and HR_ADMIN join the roles of the HR module (Role.java). Same constraint name as before,
-- so a baselined database and a new one still end up with the same schema
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN ('USER', 'ADMIN', 'EMPLOYEE', 'MANAGER', 'HR_ADMIN'));
