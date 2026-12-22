package com.relay.system.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TenantMenuDefaultsTest {
    private final TenantMenuDefaults policy = new TenantMenuDefaults(new JdbcTemplate());

    private Map<String,String> resourceParents() throws IOException {
        return new SeedCatalog(new ObjectMapper()).resources().stream()
                .filter(r -> r.realm().equals("enterprise"))
                .collect(Collectors.toMap(SeedCatalog.SeedResource::key, SeedCatalog.SeedResource::parentKey));
    }

    @Test
    void initialWorkspaceOnlyIncludesAdministration() throws IOException {
        var parents = resourceParents();
        var keys = policy.select(parents, Set.of());
        var pages = keys.stream().filter(key -> key.startsWith("page-")).toList();
        assertEquals(24, pages.size());
        assertEquals(18, pages.stream().filter(k -> parents.get(k).equals("group-enterprise-8")).count());
        assertTrue(keys.containsAll(Set.of("page-home", "page-flow", "page-access", "page-companyMail",
                "page-logs", "page-settings", "button-access-edit", "button-numbering-edit", "page-warehouseTypes",
                "page-singleUnits", "button-singleUnits-create", "button-warehouseTypes-create", "button-warehouseTypes-edit")));
        assertFalse(keys.contains("page-menus"));
        assertFalse(keys.contains("page-pr"));
        assertFalse(keys.contains("button-logs-edit"));
    }

    @Test
    void scopedOrDisabledPagesCannotGrantChildOperations() throws IOException {
        var parents = resourceParents();
        parents.remove("page-stores");
        var keys = policy.select(parents, Set.of("page-master", "button-flow-edit", "page-access"));
        assertTrue(keys.containsAll(TenantMenuDefaults.REQUIRED));
        assertTrue(keys.contains("page-flow"));
        assertFalse(keys.contains("button-flow-edit"));
        assertFalse(keys.contains("page-master"));
        assertFalse(keys.contains("button-master-edit"));
        assertFalse(keys.contains("button-stores-create"));
    }
}
