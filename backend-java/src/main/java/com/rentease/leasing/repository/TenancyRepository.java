package com.rentease.leasing.repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.leasing.entity.Lease;
import com.rentease.leasing.entity.Tenancy;

/**
 * Reads tenancies: approved applications joined with their unit, property, tenant, owner and
 * lease. Filtering by tenant, owner or "runner" (owner or manager) is how every payment and lease
 * endpoint makes sure people only see their own.
 */
@Repository
public class TenancyRepository {
    /** Which tenancies to list; null fields don't filter. */
    public record Filter(Long tenantId, Long ownerId, Long runnerId, Long id) {
        public static Filter tenant(long id) {
            return new Filter(id, null, null, null);
        }

        public static Filter owner(long id) {
            return new Filter(null, id, null, null);
        }

        /** Properties the user owns or manages. */
        public static Filter runner(long id) {
            return new Filter(null, null, id, null);
        }

        public static Filter id(long id) {
            return new Filter(null, null, null, id);
        }

        public Filter andId(long tenancyId) {
            return new Filter(tenantId, ownerId, runnerId, tenancyId);
        }
    }

    private static final String PERSON_COLUMNS = String.join(", ", personColumns("t"), personColumns("o"));

    private static String personColumns(String alias) {
        return List.of("username", "first_name", "last_name", "email", "phone", "profile_photo").stream()
            .map(col -> alias + "." + col + " AS " + alias + "_" + col).collect(Collectors.joining(", "));
    }

    private static final String TENANCY_SELECT = """
        SELECT a.id, a.tenant_id, a.unit_id, a.preferred_move_in, a.approved_at,
          u.name AS unit_name, u.monthly_rent AS unit_rent, u.status AS unit_status,
          p.id AS property_id, p.name AS property_name, p.owner_id,
          %s,
          l.id AS lease_id, l.start_date AS lease_start_date, l.end_date AS lease_end_date, l.monthly_rent AS lease_monthly_rent,
          l.deposit AS lease_deposit, l.status AS lease_status, l.terminated_at AS lease_terminated_at,
          l.lease_type AS lease_lease_type, l.contract_price AS lease_contract_price, l.term_years AS lease_term_years,
          l.interest_rate_bp AS lease_interest_rate_bp, l.reservation_fee AS lease_reservation_fee,
          l.payment_interval_months AS lease_payment_interval_months
        FROM applications a
        JOIN units u ON u.id = a.unit_id
        JOIN properties p ON p.id = u.property_id
        JOIN users t ON t.id = a.tenant_id
        JOIN users o ON o.id = p.owner_id
        LEFT JOIN leases l ON l.application_id = a.id
        WHERE a.status = 'approved' AND a.approved_at IS NOT NULL""".formatted(PERSON_COLUMNS);

    private final Db db;

    public TenancyRepository(Db db) {
        this.db = db;
    }

    /** Columns named `<prefix>_x` in `row`, as a Row { id, x, ... }. */
    public static Row person(Row row, String prefix, Object id) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        for (Map.Entry<String, Object> e : row.asMap().entrySet()) {
            if (e.getKey().startsWith(prefix + "_")) result.put(e.getKey().substring(prefix.length() + 1), e.getValue());
        }
        return new Row(result);
    }

    static Tenancy fromRow(Row r) {
        Lease lease = r.get("lease_id") != null ? Lease.of(r, "lease_") : null;
        return new Tenancy(
            r.id(), r.num("tenant_id"), r.num("unit_id"), r.str("preferred_move_in"), r.str("approved_at"), lease,
            // Tenancies approved before leases existed have no lease: billed from approval at the unit's rent.
            lease != null ? lease.startDate() : Tenancy.tenancyStart(r.str("approved_at"), r.str("preferred_move_in")),
            lease != null ? lease.monthlyRent() : r.num("unit_rent"),
            // Payment terms: a bill every `interval` months, each covering that many months.
            lease != null ? lease.interval() : 1,
            person(r, "t", r.get("tenant_id")), person(r, "o", r.get("owner_id")),
            new Tenancy.UnitInfo(r.num("unit_id"), r.str("unit_name"), r.num("unit_rent"), r.str("unit_status")),
            new Tenancy.PropertyInfo(r.num("property_id"), r.str("property_name")));
    }

    /** Approved applications (tenancies), newest approval first. */
    public List<Tenancy> find(Filter f) {
        StringBuilder sql = new StringBuilder(TENANCY_SELECT);
        List<Object> params = new ArrayList<>();
        if (f.tenantId() != null) { sql.append(" AND a.tenant_id = ?"); params.add(f.tenantId()); }
        if (f.ownerId() != null) { sql.append(" AND p.owner_id = ?"); params.add(f.ownerId()); }
        if (f.runnerId() != null) { sql.append(" AND (p.owner_id = ? OR p.manager_id = ?)"); params.add(f.runnerId()); params.add(f.runnerId()); }
        if (f.id() != null) { sql.append(" AND a.id = ?"); params.add(f.id()); }
        sql.append(" ORDER BY a.approved_at DESC, a.id DESC");
        return db.all(sql.toString(), params.toArray()).stream().map(TenancyRepository::fromRow).toList();
    }
}
