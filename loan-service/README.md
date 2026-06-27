# NeoBank Pro — Loan Service

The last business service, and architecturally distinct from everything before it: this is a **stateful approval workflow**, not a CRUD service or an event-driven consumer. A loan application moves through a small set of legal states, and the service's job is to actively prevent illegal transitions — not just process whatever request shows up.

## The Core Pattern: State Machine on the Domain Entity

```
PENDING ──approve──> APPROVED ──disburse──> DISBURSED   (both terminal)
   │                     │
   └──────reject─────────┴──reject──> REJECTED            (terminal)
```

The state machine lives in `LoanStatus` itself — each enum constant knows which statuses it's legally allowed to move to (`allowedNext()`), not scattered across `if`-checks in the service layer. `LoanApplication.transitionTo(target)` is the **single gateway** through which status is ever allowed to change: it throws `IllegalLoanStateTransitionException` (mapped to HTTP 409 Conflict) if the requested transition isn't legal from the current state.

This matters because it means "can a PENDING loan be disbursed directly, skipping approval?" has exactly one place to look in the entire codebase, and the answer is enforced at the domain object level — not something every future service method has to remember to check manually. `LoanStatusTest` exhaustively tests all 12 illegal transitions across the 4×4 status matrix via `@ParameterizedTest`, and `LoanControllerIntegrationTest` proves the same rule holds through real HTTP (attempting to disburse a still-PENDING loan returns a real 409 from a real running Spring context, not just a mocked assertion).

## EMI Calculation
`EmiCalculator` implements the standard reducing-balance formula (`EMI = P·r·(1+r)ⁿ / ((1+r)ⁿ-1)`) using `BigDecimal` throughout — never `double`/`float` for money math, since binary floating point can't represent most decimal fractions exactly. `EmiCalculatorTest` verifies the formula against a known reference value and checks the structural properties that should always hold (longer tenure → lower EMI, doubled principal → roughly doubled EMI, total repayment always exceeds principal).

## Disbursement via Feign — Reusing Account Service's Credit Endpoint
Disbursement is simply a credit operation on the borrower's chosen account — `LoanServiceImpl.disburse()` reuses Account Service's existing internal `/credit` endpoint via Feign, the same one Transaction Service calls for deposits. No new "give this account money" mechanism was built. The transition to `DISBURSED` is validated **before** the Feign call fires (fail fast on an illegal transition without wasting a network call), and if the Feign call itself fails, the loan deliberately stays `APPROVED` rather than being marked `DISBURSED` — `loanApplicationRepository.save()` is never reached on that path, so disbursement can be safely retried later without re-running the approval workflow.

## Type-Safe Configuration
Interest rates per loan type are bound via `@ConfigurationProperties` (`LoanProperties`), not `@Value("#{${...}}")` SpEL map injection — the latter works but is fragile string-parsing syntax. `@ConfigurationProperties` fails fast at startup if the YAML shape doesn't match, and is trivially testable by just instantiating the class directly (see `LoanServiceImplTest.setUp()`), with no Spring context required.

## Tech Stack
Java 21, Spring Boot 3.2.5, Spring Cloud OpenFeign, MySQL 8, Flyway.

## API Endpoints

| Method | Endpoint | Role | Notes |
|--------|----------|------|-------|
| POST | `/api/v1/loans/apply` | CUSTOMER | Submit application, EMI calculated immediately |
| GET | `/api/v1/loans/my` | CUSTOMER | Own applications, paginated |
| GET | `/api/v1/loans/pending` | MANAGER, ADMIN | FIFO review queue (oldest first) |
| GET | `/api/v1/loans/{ref}` | Owner, MANAGER, ADMIN | Single application |
| PATCH | `/api/v1/loans/{ref}/approve` | MANAGER, ADMIN | PENDING → APPROVED |
| PATCH | `/api/v1/loans/{ref}/reject` | MANAGER, ADMIN | PENDING or APPROVED → REJECTED, with reason |
| POST | `/api/v1/loans/{ref}/disburse` | MANAGER, ADMIN | APPROVED → DISBURSED, credits the account |

## Run Locally

```bash
# Requires neobank-network + account-service already running
docker network create neobank-network    # skip if already created
cd loan-service
docker-compose up --build
```
Service available at `http://localhost:8085`.

## Quick Test (curl)

```bash
# Apply
curl -X POST http://localhost:8085/api/v1/loans/apply \
  -H "X-User-Id: <customer-uuid>" -H "X-User-Role: CUSTOMER" -H "X-User-Email: cust@neobank.com" \
  -H "Content-Type: application/json" \
  -d '{"loanType":"PERSONAL","principalAmount":75000,"tenureMonths":18,"disbursementAccount":"<account-number>"}'

# Approve (note the application_ref from the apply response)
curl -X PATCH http://localhost:8085/api/v1/loans/<ref>/approve \
  -H "X-User-Id: <manager-uuid>" -H "X-User-Role: MANAGER" -H "X-User-Email: mgr@neobank.com"

# Disburse — actually credits the account via Account Service
curl -X POST http://localhost:8085/api/v1/loans/<ref>/disburse \
  -H "X-User-Id: <manager-uuid>" -H "X-User-Role: MANAGER" -H "X-User-Email: mgr@neobank.com"

# Try to disburse again, or approve an already-disbursed loan — both return 409
```

## Run Tests
```bash
mvn test
```
- `LoanStatusTest` — exhaustive parameterized test of all legal and illegal transitions, no Spring context needed.
- `LoanApplicationTest` — proves `transitionTo()` actually enforces the rules on the entity itself, including that a failed transition leaves status unchanged (not partially mutated).
- `EmiCalculatorTest` — formula correctness against a known reference value plus structural property checks.
- `LoanServiceImplTest` — full lifecycle with mocked repository/Feign client: apply, approve, reject, disburse, illegal-transition rejection, and disbursement failure leaving the loan safely `APPROVED` rather than persisting a phantom `DISBURSED` state.
- `LoanControllerIntegrationTest` — the same state machine guarantees proven through real HTTP requests and real Spring Security RBAC, including a full apply→approve→disburse happy path and two dedicated 409-conflict tests.

## Production Notes
- Interest rates are a flat fixed rate per loan type — a real system would price risk per applicant using credit score, income verification, and existing exposure. This project deliberately keeps that out of scope to stay focused on the workflow/state-machine pattern.
- There's no loan repayment tracking (EMI deduction schedule, missed-payment handling) — this project models the application→disbursement lifecycle only, not the full loan servicing lifecycle, which would be a substantial service of its own.
- Consider publishing a `LoanEvent` to Kafka on approval/rejection/disbursement (reusing the exact pattern from Transaction Service) so Notification Service could alert the customer — left out here to keep this service's scope centered on the state machine itself.
