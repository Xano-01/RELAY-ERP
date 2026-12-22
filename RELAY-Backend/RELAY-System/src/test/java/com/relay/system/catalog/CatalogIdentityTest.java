package com.relay.system.catalog;

import com.relay.system.auth.Principal;
import com.relay.system.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogIdentityTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CatalogMapper mapper = mock(CatalogMapper.class);
    private final CatalogService catalog = new CatalogService(jdbc, mapper, null, null);
    private static final String VERSION_QUERY =
            "SELECT COALESCE(MAX(meta_value),0) FROM sys_meta WHERE meta_key='permission_version'";

    private Principal principal(String name, long version) {
        return new Principal("admin", name, "admin", "platform", "", "RELAY", "session", version);
    }

    private List<Resource> resources(boolean enabled) {
        return List.of(
                new Resource("directory", "", "platform", "DIRECTORY", "Management", null, null, "", 1, true, 1),
                new Resource("page", "directory", "platform", "PAGE", "Dictionary", "dictionary",
                        "dictionary:read", "", 2, enabled, 1)
        );
    }

    @Test
    void reusesAccessOnlyAtTheAuthenticatedPermissionVersion() {
        when(jdbc.queryForObject(VERSION_QUERY, Long.class)).thenReturn(41L, 42L);
        when(mapper.resources()).thenReturn(resources(true), resources(false));

        assertEquals(List.of("dictionary:read"), catalog.identity(principal("Admin", 41)).permissions());
        var again = catalog.identity(principal("Renamed admin", 41));
        assertEquals(List.of("dictionary:read"), again.permissions());
        assertEquals("Renamed admin", again.name());
        catalog.require(principal("Admin", 41), "dictionary:read");
        verify(mapper, times(1)).resources();
        verify(jdbc, times(1)).queryForObject(VERSION_QUERY, Long.class);

        var changed = catalog.identity(principal("Admin", 42));
        assertTrue(changed.permissions().isEmpty());
        assertTrue(changed.menuKeys().isEmpty());
        assertEquals(42L, changed.permissionVersion());
        assertThrows(ApiException.class, () -> catalog.require(principal("Admin", 42), "dictionary:read"));
        verify(mapper, times(2)).resources();
    }

    @Test
    void refusesToCacheWhenPermissionsChangeWhileLoading() {
        when(jdbc.queryForObject(VERSION_QUERY, Long.class)).thenReturn(42L);
        when(mapper.resources()).thenReturn(resources(true), resources(false));

        var error = assertThrows(ApiException.class, () -> catalog.identity(principal("Admin", 41)));
        assertEquals("AUTH.PV.CHANGED", error.code());
        assertTrue(catalog.identity(principal("Admin", 42)).permissions().isEmpty());
        verify(mapper, times(2)).resources();
    }
}