package com.monssef.hrservice.db;

import com.monssef.hrservice.support.IntegrationTest;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The schema comes from the Flyway scripts in db/migration, and Hibernate only validates it (the context would not
 * start otherwise). The constraints are checked straight in SQL: they hold even if the service had a bug.
 */
class FlywayMigrationIT extends IntegrationTest {

    @Autowired
    private Flyway flyway;

    @Test
    void migratesAnEmptyDatabaseWithEveryScript() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(applied).extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        assertThat(applied).extracting(MigrationInfo::getState).containsOnly(MigrationState.SUCCESS);
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void departmentNames_shouldBeUniqueWhateverTheirCase() {
        insertDepartment("FIN", "Finance");

        assertThatThrownBy(() -> insertDepartment("FIN2", "FINANCE"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void employeeEmails_shouldBeUniqueWhateverTheirCase() {
        long position = insertPosition();
        insertEmployee("E-1", "amina@example.com", position, "ACTIVE", null);

        assertThatThrownBy(() -> insertEmployee("E-2", "AMINA@example.com", position, "ACTIVE", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void terminationDate_shouldBeSetExactlyForATerminatedEmployee() {
        long position = insertPosition();

        assertThatThrownBy(() -> insertEmployee("E-1", "a@example.com", position, "TERMINATED", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertEmployee("E-2", "b@example.com", position, "ACTIVE", "2025-01-01"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertEmployee("E-3", "c@example.com", position, "TERMINATED", "2023-12-31"))
                .isInstanceOf(DataIntegrityViolationException.class); // before the hire date
    }

    @Test
    void fixedTermContracts_shouldHaveAnEndDate() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);

        assertThatThrownBy(() -> insertContract(employee, "FIXED_TERM", "2024-01-01", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertContract(employee, "PERMANENT", "2024-06-01", "2024-05-31"))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertContract(employee, "PERMANENT", "2024-01-01", null);
    }

    @Test
    void leaveTypes_shouldStartWithTheUsualOnes() {
        assertThat(jdbcTemplate.queryForList("SELECT code FROM leave_types ORDER BY code", String.class))
                .containsExactly("ANNUAL", "MATERNITY", "SICK", "UNPAID");
        assertThat(jdbcTemplate.queryForObject("SELECT annual_days FROM leave_types WHERE code = 'SICK'", Integer.class))
                .isNull();
    }

    @Test
    void leaveTypes_shouldRefuseAnAllowanceOfZeroDays() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO leave_types (code, name, annual_days, created_at) VALUES ('X', 'X', 0, now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void leaveBalances_shouldNeverUseMoreDaysThanTheyHave() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);

        assertThatThrownBy(() -> insertBalance(employee, 18, 19)).isInstanceOf(DataIntegrityViolationException.class);
        insertBalance(employee, 18, 18);
        assertThatThrownBy(() -> insertBalance(employee, 18, 0)) // one balance per type and year
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void leaveRequests_shouldSayWhoDecided() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);

        assertThatThrownBy(() -> insertRequest(employee, "APPROVED", "2026-12-07", "2026-12-11", 5))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertRequest(employee, "PENDING", "2026-12-11", "2026-12-07", 5))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertRequest(employee, "PENDING", "2026-12-12", "2026-12-13", 0))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertRequest(employee, "PENDING", "2026-12-07", "2026-12-11", 5);
    }

    @Test
    void attendances_shouldHoldOneDayPerEmployee() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);
        insertAttendance(employee, "PRESENT", 0, "2026-12-08 09:00", null, null, null);

        assertThatThrownBy(() -> insertAttendance(employee, "PRESENT", 0, "2026-12-08 14:00", null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void attendances_shouldBeLateExactlyWithMinutesLate() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);

        assertThatThrownBy(() -> insertAttendance(employee, "LATE", 0, "2026-12-07 09:00", null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertAttendance(employee, "PRESENT", 25, "2026-12-08 09:25", null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertAttendance(employee, "ABSENT", 0, "2026-12-09 09:00", null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class); // worked out on reading, never stored
        insertAttendance(employee, "LATE", 25, "2026-12-10 09:25", null, null, null);
    }

    @Test
    void attendances_shouldCountTheTimeWorkedExactlyOnceCheckedOut() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);

        assertThatThrownBy(() -> insertAttendance(employee, "PRESENT", 0, "2026-12-07 09:00", null, 480, 0))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertAttendance(employee, "PRESENT", 0, "2026-12-08 09:00", "2026-12-08 18:00", null,
                null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertAttendance(employee, "PRESENT", 0, "2026-12-09 09:00", "2026-12-09 08:00", 0, 0))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertAttendance(employee, "PRESENT", 0, "2026-12-10 09:00", "2026-12-10 10:00", 60,
                61)).isInstanceOf(DataIntegrityViolationException.class); // more overtime than time worked
        insertAttendance(employee, "PRESENT", 0, "2026-12-11 09:00", "2026-12-11 18:00", 480, 0);
    }

    @Test
    void payslips_shouldPayTheGrossLessWhatWasWithheld_onceAMonth() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);
        insertContract(employee, "PERMANENT", "2024-01-01", null);

        assertThatThrownBy(() -> insertPayslip(employee, 1, "8903.65")) // a centime too many
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertPayslip(employee, 13, "8903.64"))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertPayslip(employee, 1, "8903.64");
        assertThatThrownBy(() -> insertPayslip(employee, 1, "8903.64"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void onboardingTasks_shouldSayWhoTickedThem_onceAPlaceInTheChecklist() {
        long employee = insertEmployee("E-1", "a@example.com", insertPosition(), "ACTIVE", null);

        assertThatThrownBy(() -> insertTask(employee, "ONBOARDING", 0, true, null))
                .isInstanceOf(DataIntegrityViolationException.class); // done, but by nobody
        assertThatThrownBy(() -> insertTask(employee, "ONBOARDING", 0, false, "hr@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertTask(employee, "TRAINING", 0, false, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertTask(employee, "ONBOARDING", 0, true, "hr@example.com");
        insertTask(employee, "OFFBOARDING", 0, false, null);
        assertThatThrownBy(() -> insertTask(employee, "ONBOARDING", 0, false, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insertTask(long employee, String type, int order, boolean done, String doneBy) {
        jdbcTemplate.update("""
                INSERT INTO onboarding_tasks (employee_id, type, sort_order, label, due_date, done, done_at, done_by,
                                              created_at, updated_at)
                VALUES (?, ?, ?, 'Remettre le badge', DATE '2024-01-05', ?, CASE WHEN ? THEN now() END, ?, now(), now())
                """, employee, type, order, done, done, doneBy);
    }

    // 10 000 gross, 268.80 CNSS, 226.00 AMO, 601.56 IR: 8 903.64 net
    private void insertPayslip(long employee, int month, String net) {
        jdbcTemplate.update("""
                INSERT INTO payslips (employee_id, contract_id, year, month, dependents, gross_salary, cnss_employee,
                                      cnss_employer, amo_employee, amo_employer, professional_expenses, taxable_income,
                                      family_deduction, income_tax, net_salary, generated_by, created_at)
                VALUES (?, (SELECT id FROM contracts WHERE employee_id = ?), 2030, ?, 0, 10000, 268.80, 1338.80, 226,
                        411, 2500, 7005.20, 0, 601.56, CAST(? AS NUMERIC), 'hr@example.com', now())
                """, employee, employee, month, net);
    }

    private void insertAttendance(long employee, String status, int late, String checkIn, String checkOut,
                                  Integer worked, Integer overtime) {
        jdbcTemplate.update("""
                INSERT INTO attendances (employee_id, work_date, check_in, check_out, status, late_minutes,
                                         worked_minutes, overtime_minutes, created_at, updated_at)
                VALUES (?, CAST(? AS TIMESTAMP)::date, CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ), ?, ?, ?, ?,
                        now(), now())
                """, employee, checkIn, checkIn, checkOut, status, late, worked, overtime);
    }

    private void insertBalance(long employee, int total, int used) {
        jdbcTemplate.update("""
                INSERT INTO leave_balances (employee_id, leave_type_id, year, total_days, used_days, created_at, updated_at)
                VALUES (?, (SELECT id FROM leave_types WHERE code = 'ANNUAL'), 2026, ?, ?, now(), now())
                """, employee, total, used);
    }

    private void insertRequest(long employee, String status, String start, String end, int days) {
        jdbcTemplate.update("""
                INSERT INTO leave_requests (employee_id, leave_type_id, start_date, end_date, days_count, status,
                                            created_at, updated_at)
                VALUES (?, (SELECT id FROM leave_types WHERE code = 'ANNUAL'), CAST(? AS DATE), CAST(? AS DATE), ?, ?,
                        now(), now())
                """, employee, start, end, days, status);
    }

    private long insertDepartment(String code, String name) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO departments (code, name, created_at) VALUES (?, ?, now()) RETURNING id",
                Long.class, code, name);
    }

    private long insertPosition() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO positions (title, department_id, created_at) VALUES ('Accountant', ?, now()) RETURNING id",
                Long.class, insertDepartment("FIN", "Finance"));
    }

    private long insertEmployee(String number, String email, long position, String status, String terminationDate) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO employees (employee_number, first_name, last_name, email, hire_date, status,
                                       termination_date, position_id, created_at, updated_at)
                VALUES (?, 'Amina', 'Benali', ?, DATE '2024-01-01', ?, CAST(? AS DATE), ?, now(), now())
                RETURNING id
                """, Long.class, number, email, status, terminationDate, position);
    }

    private void insertContract(long employee, String type, String start, String end) {
        jdbcTemplate.update("""
                INSERT INTO contracts (employee_id, type, start_date, end_date, gross_monthly_salary, weekly_hours,
                                       created_at)
                VALUES (?, ?, CAST(? AS DATE), CAST(? AS DATE), 3200, 35, now())
                """, employee, type, start, end);
    }
}
