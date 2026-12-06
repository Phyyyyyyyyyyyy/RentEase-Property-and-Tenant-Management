# Applications and Leases fixes

## 1. Release units when leases expire

**Before** — The lease API recognized an expired end date, but the unit stayed occupied and tenants could not apply for it.

**After** — The backend checks for overdue leases at startup and every minute. The end date is inclusive in Manila time. When the unit's latest approved tenancy expires, the lease becomes expired and its unit becomes vacant. Earlier tenancies keep their history and cannot free a newer tenant's unit. Renewing the most recent expired lease restores occupancy if its new end date covers today.

**Verify** — Give a current lease yesterday's end date, run the expiry check, and confirm that the unit appears as vacant in Browse. Repeat with an older lease for an occupied unit that has a newer tenancy. The newer tenant keeps the unit.

## 2. Show why an application was rejected

**Before** — A manual rejection gave the tenant a generic notice. The reason for automatic rejection appeared in the notification only.

**After** — Owners and property managers enter a reason of up to 255 characters for a manual rejection. The tenant receives that reason in the notification and can read it in My Applications. Automatically rejected applications record that the unit has been rented. Older rejections with no recorded reason remain visible.

**Verify** — Try to reject an application with a blank reason, then reject it with a valid reason. Check the tenant's notification and application card. Approve another application for a unit with multiple applicants and check the other applicant's recorded reason.

## 3. Notify property staff of withdrawals

**Before** — Withdrawing a pending application updated its status without alerting the owner.

**After** — The owner and any assigned property manager receive an in-app notification identifying the tenant and unit, with a link to withdrawn applications. The status change and notification are saved together. A duplicate request sends no second notification.

**Verify** — Withdraw a pending application and open the notification as the owner. It opens the Withdrawn tab. Repeat the withdrawal request and check that the inbox still contains a single withdrawal notice.

## 4. Block applications while the tenant has an active rental

**Before** — A tenant could apply for a different vacant unit while renting. An earlier pending application could also be approved while the tenant had an active rental.

**After** — The property page explains the restriction and disables application submission. The API checks the tenant's current tenancy on submission and approval. Expired and terminated leases allow new applications. If an owner later tries to reactivate an expired lease after the tenant started another rental, the renewal is refused.

**Verify** — As a tenant with an active rental, open another vacant property and try to submit through the API. Check that the UI explains the restriction and the API refuses the request. After the lease expires or is terminated, try again.

## 5. Move application endpoints to the Applications module

**Before** — The property controller handled rental applications alongside browsing and property management.

**After** — The upstream backend refactor moved submission, listing, editing, withdrawal, and owner or manager decisions to `leasing/controller/ApplicationsController`. This change records the new module and checks all seven routes. The existing API URLs, HTTP methods, and role permissions continue to work.

**Verify** — Run the routing check, then exercise the existing tenant and owner application flows through their current URLs.
