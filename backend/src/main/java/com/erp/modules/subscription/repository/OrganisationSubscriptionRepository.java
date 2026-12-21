package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.OrganisationSubscription;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Subscriptions, plus the four counts a cap is checked against (ADR-0069 D-5). The counts are native
 * SQL on purpose: they span IAM and POS tables, and counting by SQL keeps this module from importing
 * another module's repositories or entities.
 */
public interface OrganisationSubscriptionRepository
        extends JpaRepository<OrganisationSubscription, Long> {

    Optional<OrganisationSubscription> findByOrganisationId(Long organisationId);

    /**
     * The user SEATS a tenant uses (ADR-0075 D-4, owner ruling 2026-12-10): active users whose
     * active role grants confer at least one permission beyond the built-in WAITER bundle. A user
     * with no roles, or only waiter-level ones, takes no seat. If the global WAITER role is missing,
     * every permission counts - the safe direction.
     */
    @Query(value = "SELECT count(*) FROM app_users u "
            + "WHERE u.organisation_id = :org AND u.status = 'ACTIVE' AND u.is_root = false "
            + "AND EXISTS (SELECT 1 FROM user_role ur "
            + "  JOIN roles r ON r.id = ur.role_id AND r.status = 'ACTIVE' "
            + "  JOIN role_permission rp ON rp.role_id = r.id "
            + "  JOIN permissions p ON p.id = rp.permission_id "
            + "  WHERE ur.user_id = u.id AND ur.revoked_at IS NULL "
            + "  AND p.code NOT IN (SELECT wp.code FROM roles w "
            + "    JOIN role_permission wrp ON wrp.role_id = w.id "
            + "    JOIN permissions wp ON wp.id = wrp.permission_id "
            + "    WHERE w.code = 'WAITER' AND w.organisation_id IS NULL))", nativeQuery = true)
    long countSeats(@Param("org") Long organisationId);

    /**
     * Takes the tenant's subscription row FOR UPDATE, so two requests adding to the same tenant
     * check its cap one after the other (ADR-0075 D-4). Returns the row id, or empty without a plan.
     */
    @Query(value = "SELECT id FROM organisation_subscriptions WHERE organisation_id = :org "
            + "FOR UPDATE", nativeQuery = true)
    java.util.Optional<Long> lockForCapCheck(@Param("org") Long organisationId);

    /** The tenant's first live company: where its subscription notices are raised. */
    @Query(value = "SELECT c.id FROM companies c WHERE c.organisation_id = :org "
            + "AND c.status <> 'ARCHIVED' ORDER BY c.id LIMIT 1", nativeQuery = true)
    java.util.Optional<Long> primaryCompanyId(@Param("org") Long organisationId);

    /** Name, TIN and VRN of a company, for an invoice's seller or buyer block. */
    interface PartyRow {
        String getName();

        String getTin();

        String getVrn();
    }

    @Query(value = "SELECT COALESCE(c.legal_name, c.name) AS name, c.tax_id AS tin, c.vrn AS vrn "
            + "FROM companies c WHERE c.id = :id", nativeQuery = true)
    java.util.Optional<PartyRow> partyOfCompany(@Param("id") Long companyId);

    @Query(value = "SELECT count(*) FROM branches b JOIN companies c ON c.id = b.company_id "
            + "WHERE c.organisation_id = :org AND b.status <> 'ARCHIVED' "
            + "AND c.status <> 'ARCHIVED'", nativeQuery = true)
    long countBranches(@Param("org") Long organisationId);

    @Query(value = "SELECT count(*) FROM companies c "
            + "WHERE c.organisation_id = :org AND c.status <> 'ARCHIVED'", nativeQuery = true)
    long countCompanies(@Param("org") Long organisationId);

    @Query(value = "SELECT count(*) FROM pos_tills t JOIN companies c ON c.id = t.company_id "
            + "WHERE c.organisation_id = :org AND t.status = 'ACTIVE'", nativeQuery = true)
    long countActiveTills(@Param("org") Long organisationId);

    /** Non-archived products across the tenant's companies (the products cap, owner 2026-12-10). */
    @Query(value = "SELECT count(*) FROM products p JOIN companies c ON c.id = p.company_id "
            + "WHERE c.organisation_id = :org AND p.status <> 'ARCHIVED'", nativeQuery = true)
    long countProducts(@Param("org") Long organisationId);

    /** Who recorded a payment, for the history table (platform console only). */
    @Query(value = "SELECT u.username FROM app_users u WHERE u.id = :id", nativeQuery = true)
    Optional<String> usernameOf(@Param("id") Long userId);
}
