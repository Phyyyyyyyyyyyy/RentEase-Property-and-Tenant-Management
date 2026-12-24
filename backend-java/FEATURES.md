# RentEase backend: features and layers

The Java backend (`backend-java/src/main/java/com/rentease/`) is split **by feature**. Each
feature folder has the same four layers:

| Layer | What goes there | Rule |
|---|---|---|
| `entity/` | One Java `record` per table row (or per worked-out object such as a report). Also holds the fixed choices for that thing, such as statuses, types and labels. | No SQL, no HTTP. |
| `repository/` | **All the SQL** for that feature's tables. | Only place that talks to the database. |
| `service/` | The rules: validation, permission checks, transactions, notifications, and every **non-CRUD function**. | Calls repositories, never builds SQL. |
| `controller/` | The REST endpoints (`@RestController`): read the request, call a service, return JSON. `*Json` files build the JSON the React app reads. | No SQL and no business rules. |

How a request flows: **React page → Controller → Service → Repository → PostgreSQL**

The URLs, JSON and messages are the same as before the split, so the React frontend did not
change. All 240 backend tests were run before and after: the same 20 tests fail in both runs,
and they were already failing before the split. No new failures.

---

## Folder map

```
com/rentease/
├── properties/   MEMBER 1: Properties, Units, Photos, Expenses, Financial reports
├── leasing/      MEMBER 2: Rental applications, Leases
├── admin/        MEMBER 2: Admin user & role management, referral codes
├── payments/     MEMBER 3: Payments, billing, wallet, receipts, statements, notifications
├── accounts/     Shared: sign up / log in / profile, dashboards
├── setup/        Shared: demo data (Seed) and first admin (Bootstrap)
└── auth, config, db, http, media, util, web   Shared plumbing (sessions, DB helper, uploads, ...)
```

---

## Member 1: Properties (`properties/`)

| Layer | Files |
|---|---|
| entity | `Property`, `Unit`, `PropertyPhoto`, `Expense`, `FinancialReport` |
| repository | `PropertyRepository`, `UnitRepository`, `PropertyPhotoRepository`, `ExpenseRepository` |
| service | `PropertyService`, `UnitService`, `PropertyPhotoService`, `ExpenseService`, `FinancialReportService` |
| controller | `PropertiesController`, `UnitsController`, `PropertyPhotosController`, `BrowseController`, `ExpensesController`, `FinancialReportsController`, `PropertyJson` |

**CRUD**
- Property: create / list / view / edit / delete (`/api/owner/properties/`)
- Unit: create / view / edit / delete (`/api/owner/properties/{id}/units/`, `/api/owner/units/{id}/`)
- Photo: upload / delete (`/api/owner/properties/{id}/photos/`, `/api/owner/photos/{id}/`)
- Expense: add / list / delete (`/api/owner/expenses/`)

**Non-CRUD functions**
- `PropertyService.browse`: tenant search by name/address/city, type, max rent, "available only".
  Vacant properties are listed first, and "starts at" is the cheapest vacant unit.
- `PropertyService.setManager`: owner assigns or removes a Property Manager.
- `PropertyService.delete` / `UnitService.delete`: **delete protection**. A property or unit with
  a tenancy or payment on record can't be deleted.
- `UnitService` (rent-to-own rules): contract price, term, interest, reservation fee, and
  "monthly payment can't exceed the contract price"; payment interval of 1 to 12 months.
- `PropertyPhotoService.add`: max 10 photos, 5 MB each, real images only. It locks the
  property row so two uploads at once can't go over 10.
- `PropertyPhotoService.makeCover`: picks the cover photo.
- `FinancialReportService.report`: income (confirmed payments) minus expenses, per property
  and per category.
- `FinancialReportService.monthlyTotals`: 6 or 12-month income vs expenses chart.
- `FinancialReportsController.export`: report as a CSV file.

---

## Member 2: Applications & Leases (`leasing/`) + Admin (`admin/`)

| Layer | Files |
|---|---|
| entity | `RentalApplication`, `Lease`, `Tenancy` (an approved application with its unit, people and lease) |
| repository | `ApplicationRepository`, `LeaseRepository`, `TenancyRepository` |
| service | `ApplicationService`, `LeaseService` |
| controller | `ApplicationsController`, `LeasesController`, `ApplicationJson` |
| admin entity | `ReferralCode` (users use `accounts/entity/User`) |
| admin repository | `AdminUserRepository`, `ReferralCodeRepository` |
| admin service | `AdminUserService`, `ReferralCodeService` |
| admin controller | `AdminController`, `ReferralsController` |

**CRUD**
- Application: tenant applies / lists / views / edits (`/api/browse/{id}/apply/`, `/api/applications/`)
- Lease: tenant lists; owner/manager edits the deposit (`/api/leases/`, `/api/owner/leases/{id}/`)
- Admin users: create / list / view / edit, including role and active flag (`/api/admin/users/`)
- Referral codes: create / list / edit / delete (`/api/admin/referral-codes/`)

**Non-CRUD functions**
- `ApplicationService.decide` (**approve / reject**). Approve runs in one transaction:
  1. Marks the unit occupied, only if it is still vacant.
  2. Approves the application.
  3. Creates the lease.
  4. Rejects every other pending application for that unit.
  5. Notifies everyone.
- `ApplicationService.withdraw`: the tenant withdraws a pending application.
- `ApplicationService.tenantList` / `runnerList`: status tabs with counts (Pending, Approved, ...).
- `LeaseService.createLease`: a 12-month lease, or the contract term for rent-to-own. It starts
  on the move-in date, never before approval.
- `LeaseService.renew`: extend the end date, optionally with a new rent.
- `LeaseService.terminate`: end the lease today and free the unit.
- `LeaseService.backfillLeases`: runs at startup and gives old approved tenancies a lease.
- `Lease.stateOn(day)`: active / expired / terminated.
- `ReferralCodeService`: generates sign-up codes that decide a new user's role.
- `AdminUserService.update`: changing a password or deactivating a user ends their sessions.
  An admin can't demote or deactivate themselves.

---

## Member 3: Payments & Notifications (`payments/`)

| Layer | Files |
|---|---|
| entity | `Payment`, `Ledger` (+ `Ledger.Line`), `UtilityBill`, `WalletTransaction`, `Notification` |
| repository | `PaymentRepository`, `RentChargeRepository`, `UtilityBillRepository`, `WalletRepository`, `StripeCheckoutRepository`, `NotificationRepository` |
| service | `BillingService`, `PaymentService`, `WalletService`, `StripeService` (+ `StripeClient`), `NotificationService`, `ReceiptService`, `StatementService` |
| controller | `PaymentsController`, `WalletController`, `StripeController`, `NotificationsController`, `ReceiptsController`, `StatementsController`, `PaymentJson` |

**CRUD**
- Payment: owner records / lists; tenant lists their history (`/api/payments/`, `/api/owner/payments/`)
- Utility bill: owner creates; tenant lists (`/api/owner/payments/tenancy/{id}/utilities/`)
- Notification: list / mark read / mark all read (`/api/notifications/`)

**Non-CRUD functions**
- `BillingService.syncCharges`: creates the monthly (or every-N-months) rent bills. It needs no
  scheduled job; bills are added when a page opens.
- `BillingService.buildLedger`: confirmed money pays the oldest bill first. It works out the
  balance, credit, **overdue** amount and this month's bill.
- `PaymentService.decide`: **confirm / reject / void** a payment. Only one person can handle it.
- `WalletService` (the sandbox wallet; it replaced the old GCash gateway):
  - `topUp`: simulated GCash or Maya top-up.
  - `payRent`, `payTenantCharge`, `payUtilityBill`: money moves from the tenant's wallet to the
    owner's wallet in one locked transaction, and the payment is confirmed at once.
  - `MOCK_WALLET` off (the default on a real database): none of these run; history stays readable.
- `PaymentService.recordUtilityPaid`: the owner marks a utility bill paid. Voiding that payment
  makes the bill unpaid again.
- `StripeService` (card payment demo, Stripe test mode only, off without a test key):
  - `start`: opens a checkout on Stripe's page.
  - `sync`: asks Stripe which checkouts were paid and records each one once.
- `NotificationService.remindTenant`: **reminders**. One when rent is due within 5 days, and one
  each month while rent is overdue. A dedupe key stops repeats.
- `NotificationService.notify`: used by every feature for application, payment and lease
  messages.
- `ReceiptService.receipt`: official receipt RE-000123 for any confirmed payment.
- `StatementService.buildStatement`: statement of account (JSON or CSV), including rent-to-own
  remaining balance and percent paid.

---

## Shared parts (not one member's feature)

- `accounts/`: register, log in, profile, and each role's dashboard.
  `DashboardService` reads from the three features above.
- `setup/`: `Seed` (demo data) and `Bootstrap` (first admin account).
- `http/`: `@Endpoint(roles=...)` (who may call an endpoint), `@CurrentUser` (the signed-in
  user), `Form` (validation), `ApiException` (error responses), `Ids` (parsing ids from URLs).
- `db/`: `Db` (run SQL, transactions) and `Row` (one result row).
- `media/`: photo storage (Supabase Storage on the live site, local disk otherwise).

## Building and testing

```
cd backend-java
mvnw.cmd -q test-compile     # compile
mvnw.cmd test                # 240 tests on a throwaway embedded PostgreSQL (never the live DB)
```
