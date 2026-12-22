package com.relay.mdm;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.relay.mdm.MdmStore.map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MasterDataServiceTest {
    private final MdmStore store = mock(MdmStore.class);
    private final MasterDataService service = new MasterDataService(
            store, mock(SystemGateway.class), mock(ProductService.class), mock(NumberingService.class));
    private final SystemGateway.Actor actor = new SystemGateway.Actor("TENANT", "user", "Test",
            Set.of("measures:create", "supplierTypes:create", "supplierTypes:edit", "supplierTypes:delete",
                    "supplierTypes:read", "providers:read", "providers:create"), "Bearer test");

    private void unitReferences() {
        when(store.one(contains("FROM mdm_single_unit"), anyMap()))
                .thenReturn(map("code", "BOX", "name", "箱", "enabled", true, "allowDecimal", true));
        when(store.rows(contains("SELECT code,name,enabled,allow_decimal"), anyMap()))
                .thenReturn(List.of(
                        map("code", "BOX", "name", "箱", "enabled", true, "allowDecimal", true),
                        map("code", "EA", "name", "个", "enabled", true, "allowDecimal", false),
                        map("code", "KG", "name", "千克", "enabled", true, "allowDecimal", true)));
    }

    private Map<String,Object> plan(String unit, String quantity) {
        return map("code", "PLAN-TEST", "name", "测试换算", "baseUnit", "BOX", "enabled", true,
                "units", List.of(map("unitCode", unit, "unitsPerBase", quantity)));
    }

    @Test
    void rejectsFractionalQuantityForIntegerUnit() {
        unitReferences();
        var error = assertThrows(MdmException.class,
                () -> service.save(actor, MdmDefinitions.UNITS, null, plan("EA", "1.5"), true));
        assertTrue(error.getMessage().contains("不允许小数"));
        verify(store, never()).insert(eq("mdm_unit_line"), anyMap());
    }

    @Test
    void acceptsIntegerAndDecimalUnitsAccordingToTheirDefinition() {
        unitReferences();
        service.save(actor, MdmDefinitions.UNITS, null, plan("EA", "12"), true);
        verify(store).insert(eq("mdm_unit_line"), argThat(row ->
                "EA".equals(row.get("unitCode")) && ((BigDecimal) row.get("unitsPerBase")).compareTo(BigDecimal.valueOf(12)) == 0));

        service.save(actor, MdmDefinitions.UNITS, null, plan("KG", "1.5"), true);
        verify(store).insert(eq("mdm_unit_line"), argThat(row ->
                "KG".equals(row.get("unitCode")) && ((BigDecimal) row.get("unitsPerBase")).compareTo(new BigDecimal("1.5")) == 0));
    }

    private void categories() {
        when(store.rows(contains("SELECT id,code,parent_id,enabled"), anyMap()))
                .thenReturn(List.of(
                        map("id", "root", "code", "ROOT", "enabled", true),
                        map("id", "child", "code", "CHILD", "parentId", "root", "enabled", true)));
    }

    @Test
    void storesParentIdFromCategoryCode() {
        categories();
        service.save(actor, MdmDefinitions.SUPPLIER_TYPES, null,
                map("code", "NEW", "name", "新分类", "parentId", "ROOT", "enabled", true), true);
        verify(store).insert(eq("mdm_partner_category"), argThat(row ->
                "root".equals(row.get("parentId")) && "SUPPLIER".equals(row.get("categoryType"))));
    }

    @Test
    void rejectsMovingParentUnderItsDescendant() {
        categories();
        when(store.find(MdmDefinitions.SUPPLIER_TYPES, "TENANT", "root"))
                .thenReturn(map("id", "root", "code", "ROOT", "name", "一级分类", "enabled", true, "version", 1));
        var error = assertThrows(MdmException.class, () -> service.save(actor, MdmDefinitions.SUPPLIER_TYPES, "root",
                map("code", "ROOT", "name", "一级分类", "parentId", "child", "enabled", true, "version", 1), true));
        assertTrue(error.getMessage().contains("不能循环"));
        verify(store, never()).change(anyString(), anyString(), anyString(), anyLong(), anyMap());
    }

    @Test
    void categoryTreeReturnsOnlyTheScopedCategoryAndMemberData() {
        var categories = List.of(map("id", "root", "name", "一级分类"));
        var members = List.of(map("id", "supplier", "categoryId", "root", "name", "测试供应商"));
        when(store.rows(contains("SELECT id,code,name,enabled,parent_id FROM mdm_partner_category"), anyMap())).thenReturn(categories);
        when(store.rows(contains("SELECT id,code,name,enabled,category_id FROM mdm_partner"), anyMap())).thenReturn(members);
        assertEquals(map("categories", categories, "members", members),
                service.categoryTree(actor, MdmDefinitions.SUPPLIER_TYPES));
        var categoryOnly = new SystemGateway.Actor("TENANT", "other", "Test", Set.of("supplierTypes:read"), "Bearer test");
        assertEquals(List.of(), service.categoryTree(categoryOnly, MdmDefinitions.SUPPLIER_TYPES).get("members"));
    }
}