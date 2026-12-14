package com.aerospace.auth_service.entity;

// Single source of truth for every role in the platform. DataSeeder seeds exactly these,
// and the frontend (App.tsx route guards) uses the same names. Add a role HERE first.
public enum RoleName {
    STORE_KEEPER,
    QA_INSPECTOR,
    PRODUCTION_ENGINEER,
    PROCUREMENT_OFFICER,
    MANAGER,
    ADMIN,
    SUPPLIER,
    PRODUCTION_SUPERVISOR,
    MAINTENANCE_ENGINEER,
    SALES_EXECUTIVE,
    SALES_MANAGER,
    WAREHOUSE_OPERATOR,
    FINANCE_MANAGER,
    ACCOUNTANT
}
