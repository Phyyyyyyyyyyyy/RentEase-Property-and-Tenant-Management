# Applications and Leases fixes

## 1. Release units when leases expire

**Before** — The lease API recognized an expired end date, but the unit stayed occupied and tenants could not apply for it.

**After** — The backend checks for overdue leases at startup and every minute. The end date is inclusive in Manila time. When the unit's latest approved tenancy expires, the lease becomes expired and its unit becomes vacant. Earlier tenancies keep their history and cannot free a newer tenant's unit. Renewing the most recent expired lease restores occupancy if its new end date covers today.

**Verify** — Give a current lease yesterday's end date, run the expiry check, and confirm that the unit appears as vacant in Browse. Repeat with an older lease for an occupied unit that has a newer tenancy. The newer tenant keeps the unit.
