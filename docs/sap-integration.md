# SAP SuccessFactors integration

hr-sync-service keeps hr-service in step with SAP SuccessFactors, the HR system of record of the company:

- **SAP → hr-service**: the import reads every employment of SuccessFactors and creates, updates or terminates the
  employee of the same number in hr-service. Every night at 2:00 (Casablanca time), or on demand.
- **hr-service → SAP**: an employee hired in hr-service (`employee.created`) is created in SuccessFactors, unless SAP
  already has them.

SAP is the reference for who works in the company and where; hr-service for everything SAP does not give (phone,
dependents, contracts, leaves, payroll). Each run writes a line in `sync_log`, read with `GET /api/sync/logs`
([api.md](api.md#hr-sync)).

```mermaid
flowchart LR
    SF[(SAP SuccessFactors<br/>OData v2)]
    SYNC[hr-sync-service]
    HR[hr-service]
    R[(Redis)]
    MQ[[RabbitMQ<br/>employee.created]]
    SF -- "EmpEmployment, FODepartment, FOJobCode" --> SYNC
    SYNC -- "PUT /internal/employees/{number}" --> HR
    HR -- outbox --> MQ --> SYNC
    SYNC -- "POST /odata/v2/upsert" --> SF
    SYNC <-- "department and job code names, 1 h" --> R
```

## Profiles

| Profile | SAP | When |
|---|---|---|
| `mock` (default) | WireMock (`infra/wiremock`), at `SAP_BASE_URL` (`http://localhost:8089`, `http://wiremock:8080` in Compose) | Development, tests, the demo server |
| `sap` | A real tenant, every value from the `SAP_*` variables below; a missing one stops the startup | A company with SuccessFactors |

In Compose, `HR_SYNC_PROFILE=sap` in `infra/.env` switches to a real tenant (the `wiremock` container then runs
for nothing).

The WireMock stubs answer like a tenant: the two OAuth endpoints, six employments on two pages (`__next`), three
departments, four job codes, `User` found for the known numbers and 404 for the others, an upsert that accepts
everything. E1005 has left (an end date), E1006 has no email: the first import reads 6, creates 4, skips 1 and
fails 1.

## Authentication

SuccessFactors gives an OAuth2 access token for a SAML assertion (grant type
`urn:ietf:params:oauth:grant-type:saml2-bearer`). The tenant makes the assertion itself from the private key of the
OAuth2 client:

1. `POST /oauth/idp` (form): `client_id`, `user_id`, `token_url`, `private_key` → the assertion, Base64.
2. `POST /oauth/token` (form): `client_id`, `company_id`, `grant_type`, `assertion` → `access_token`, `expires_in`.

The token (24 h) is kept in memory and renewed 5 minutes before it expires (`sap.token-renew-before`): two calls a
day, not two per request. A 401 on an OData call drops it and the call is tried once more with a new token. Neither
the private key nor the token is ever logged.

### Registering the OAuth2 client in the tenant

1. **Admin Center → Manage OAuth2 Client Applications → Register Client Application**: any name, the URL of the
   application, and **Generate X.509 Certificate** (common name: the technical user). Download it: the private key
   in the file goes to `SAP_PRIVATE_KEY` (the Base64 between the BEGIN and END lines, on one line), the **API Key**
   shown after saving to `SAP_CLIENT_ID`.
2. A **technical user** (`SAP_USER_ID`) with a role giving, in **Manage Permission Roles**:
   - Employee Central API: OData read and write access to Foundation Objects, Employee Central HRIS OData API
     (editable);
   - User Permissions: read and edit of `User`, `PerPerson`, `PerPersonal`, `PerEmail`, `EmpEmployment`, `EmpJob`,
     with a target population of all employees;
   - Manage Hires: the hire event reason (`SAP_HIRE_EVENT_REASON`).
3. The **company id** (`SAP_COMPANY_ID`) is under your name, top right → Show version information; the **API server**
   (`SAP_BASE_URL`) depends on the data center (list in the SAP note 2215682), e.g. `https://api4.successfactors.com`.

| Variable | Profile `sap` | |
|---|---|---|
| `SAP_BASE_URL` | required | API server of the tenant |
| `SAP_COMPANY_ID` | required | Company id |
| `SAP_CLIENT_ID` | required | API key of the OAuth2 client |
| `SAP_USER_ID` | required | Technical user |
| `SAP_PRIVATE_KEY` | required, **secret** | Private key of the certificate of the OAuth2 client, Base64 |
| `SAP_HIRE_COMPANY` | required | `FOCompany` external code of the legal entity of a new hire |
| `SAP_HIRE_EVENT_REASON` | `HIRNEW` | `FOEventReason` external code of a hire |
| `SAP_HIRE_EMAIL_TYPE` | required | Picklist option id of a business email (`PerEmail.emailType`) |
| `SYNC_IMPORT_CRON` | `0 0 2 * * *` | When the import runs, Casablanca time; `-` turns it off (manual imports only) |

## SAP → hr-service: the import

```
GET /odata/v2/EmpEmployment?$select=userId,startDate,endDate,userNav/email,
    personNav/personalInfoNav/firstName,personNav/personalInfoNav/lastName,
    jobInfoNav/department,jobInfoNav/jobCode,jobInfoNav/managerId
  &$expand=userNav,personNav/personalInfoNav,jobInfoNav
  &paging=snapshot&customPageSize=100&$format=json
```

Snapshot paging: SuccessFactors keeps the list as it was at the first page and gives each next page in `__next`,
followed until there is none. Only a `__next` on the same scheme and host is followed. `PerPersonal` and `EmpJob`
are effective-dated: without a date in the query, SAP gives the record of today.

The names of a department and of a job code come from `FODepartment` and `FOJobCode`
(`$filter=externalCode eq 'FIN'`), kept one hour in Redis (`hr-sync::sap-departments::FIN`,
`hr-sync::sap-job-codes::ACC`, `sap.reference-cache-ttl`). An unknown code is not cached. Redis down only costs the
calls: the import goes on without the cache.

The employees are then sent managers first (a loop in the managers goes last, for hr-service to refuse), one
`PUT /internal/employees/{number}` each, with a service token. The upsert is idempotent: an employee unchanged in SAP
comes back `UNCHANGED`, and a call lost on the way is sent again.

| hr-service | SAP | |
|---|---|---|
| `employeeNumber` | `EmpEmployment.userId` | Letters, digits, `-` and `_`, 20 at most, or the employee fails |
| `firstName`, `lastName` | `PerPersonal.firstName`, `.lastName` | Required |
| `email` | `User.email` | Required |
| `hireDate` | `EmpEmployment.startDate` | Required |
| department `code` | `EmpJob.department` | Required; created in hr-service if it has no such code |
| department `name` | `FODepartment.name` | Must exist in SAP |
| position `title` | `FOJobCode.name` of `EmpJob.jobCode` | Must exist in SAP; created in the department if missing |
| manager | `EmpJob.managerId` | `NO_MANAGER` or empty: none |
| `terminationDate` | `EmpEmployment.endDate` | The employee leaves in hr-service |

What hr-service does with each one:

| In hr-service | In SAP | Outcome |
|---|---|---|
| Unknown | Working | `CREATED`, with the onboarding checklist and `employee.created` |
| Unknown | Left | `SKIPPED`: a former employee is not created |
| Active | Same values | `UNCHANGED` |
| Active | Other values | `UPDATED` |
| Active | Left | `TERMINATED` (offboarding checklist, `employee.terminated`) |
| Left | Left | `UNCHANGED`: the date of hr-service stays |
| Left | Working | Error 409: a return is not synchronized |

A field missing in SAP, or an employee refused by hr-service (a 400, 404 or 409: email taken, a manager who left),
is written to the log with its reason and the import goes on: the line ends `PARTIAL`. SAP or hr-service unavailable
stops it, `FAILED`, with what was done until then; the next import does the rest.

One import at a time: a second one while the first runs gets a 409 (the scheduled one is skipped). An import still
`RUNNING` after 2 hours (the instance died) is marked `FAILED` at the next start.

## hr-service → SAP: new hires

hr-sync-service reads `employee.created` (queue `hr-sync-service.employee-created`). It first asks SAP for
`User('E2001')`: if SAP has them, they came from SAP through the import, and nothing is sent (`SKIPPED`, no loop).
Otherwise one `POST /odata/v2/upsert` creates the six entities of a hire, in the order SuccessFactors needs them:

| Entity | Key | Fields |
|---|---|---|
| `User` | `userId` | `userId` and `username` = `employeeNumber`, `status` active, `firstName`, `lastName`, `email`, `hireDate` |
| `PerPerson` | `personIdExternal` | `personIdExternal` = `employeeNumber` |
| `EmpEmployment` | `personIdExternal`, `userId` | `startDate` = `hireDate` |
| `EmpJob` | `seqNumber` 1, `startDate`, `userId` | `company` (`SAP_HIRE_COMPANY`), `eventReason` (`SAP_HIRE_EVENT_REASON`), `department` = `departmentCode`, `jobTitle` = `positionTitle`, `managerId` = `managerEmployeeNumber` or `NO_MANAGER` |
| `PerPersonal` | `personIdExternal`, `startDate` | `firstName`, `lastName` |
| `PerEmail` | `emailType`, `personIdExternal` | `emailType` (`SAP_HIRE_EMAIL_TYPE`), `emailAddress`, `isPrimary` true |

The upsert answers with a status per entity: anything but `OK` on one of them is a refusal. The job code is left to
SAP (hr-service has none): HR completes it in SuccessFactors.

A failure writes a `FAILED` line with its reason: SAP unavailable, or SAP refusing the employee (a 4xx, an entity
not `OK`, with SAP's message). The event is then tried again like any failing event (5 attempts, 1 s to 8 s apart,
one log line each), then kept in the dead letter queue. An event already handled (same id) is skipped, and an event
tried again after SAP got it finds the `User` there and stops.

## Resilience

| | SAP | hr-service |
|---|---|---|
| Timeouts | connect 5 s, read 30 s | connect 2 s, read 5 s |
| Retries | 3 attempts, 1 s then 2 s: refused, dropped, 5xx, 429 | 3 attempts, 200 then 400 ms: refused, dropped, 5xx, not in Eureka |
| Circuit breaker | half of the last 10 calls failed or slower than 20 s: open 60 s | half of the last 10 failed or slower than 3 s: open 10 s |
| Never retried | a timeout (the call may have been done), a 4xx other than 429 | a timeout, a 400, 404 or 409 |

A breaker open stops the import at once instead of waiting for the timeouts. 401 (even with a new token) and 403
count as SAP unavailable: credentials refused are fixed in the configuration, not by the employee.

The HTTP client speaks HTTP/1.1: the JDK client tries an upgrade to HTTP/2 over plain HTTP otherwise, which some
proxies and WireMock cancel.

## Limits

- One instance: the token is in memory and the import lock is in the database, so a second instance is safe but asks
  for its own token.
- No delta: each import reads every employment (SuccessFactors allows `lastModifiedDateTime` filters; not needed at
  this size).
- Only the current job: a future-dated change in SAP is imported on its date.
- Not synchronized back to SAP: updates and terminations made in hr-service. SAP stays the reference: the next import
  puts back what SAP says.
- A department created in hr-service has no `FODepartment` in SAP: a new hire in it is refused by SAP until HR
  creates it there.
