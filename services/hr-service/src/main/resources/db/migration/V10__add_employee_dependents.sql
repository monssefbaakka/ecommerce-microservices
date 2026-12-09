-- The dependents of an employee (spouse, children): each one takes a share off their income tax. 0 for the
-- employees already there, until HR sets it
ALTER TABLE employees
    ADD COLUMN dependents INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT employees_dependents_check CHECK (dependents BETWEEN 0 AND 20);
