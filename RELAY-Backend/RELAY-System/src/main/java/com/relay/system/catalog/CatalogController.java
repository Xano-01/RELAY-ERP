package com.relay.system.catalog;

import com.relay.system.auth.Principal;
import com.relay.system.common.ApiResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private final CatalogService catalog;private final DictionaryService dictionaries;private final JdbcTemplate jdbc;
    private final TenantAccessService access;
    public CatalogController(TenantAccessService access,CatalogService catalog,DictionaryService dictionaries,JdbcTemplate jdbc){this.access=access;this.catalog=catalog;this.dictionaries=dictionaries;this.jdbc=jdbc;}
    @GetMapping("/health") public ApiResponse<Map<String,String>> health(){jdbc.queryForObject("SELECT 1",Integer.class);return ApiResponse.ok(Map.of("status","UP"));}
    @GetMapping("/platform/resources") public ApiResponse<CatalogService.Catalog> resources(@RequestAttribute("principal")Principal principal){return ApiResponse.ok(catalog.catalog(principal));}
    @PostMapping("/platform/resources") public ApiResponse<Resource> saveResource(@RequestAttribute("principal")Principal principal,@RequestBody CatalogService.ResourceInput input){return ApiResponse.ok(catalog.saveResource(principal,input));}
    @DeleteMapping("/platform/resources/{key}")
    public ApiResponse<Void> deleteResource(@RequestAttribute("principal")Principal principal,@PathVariable String key,@RequestParam long version){
        catalog.deleteResource(principal,key,version);
        return ApiResponse.ok(null);
    }
    @GetMapping("/platform/resources/{key}/tenants") public ApiResponse<List<String>> resourceTenants(@RequestAttribute("principal")Principal principal,@PathVariable String key){return ApiResponse.ok(catalog.resourceTenants(principal,key));}
    @PutMapping("/platform/resources/{key}/tenants") public ApiResponse<Void> saveResourceTenants(@RequestAttribute("principal")Principal principal,@PathVariable String key,@RequestBody CatalogService.TenantsInput input){catalog.saveResourceTenants(principal,key,input);return ApiResponse.ok(null);}
    @GetMapping("/platform/tenant-options") public ApiResponse<List<CatalogService.TenantOption>> tenantOptions(@RequestAttribute("principal")Principal principal){return ApiResponse.ok(catalog.tenantOptions(principal));}
    @GetMapping("/platform/dictionaries") public ApiResponse<List<DictionaryType>> types(@RequestAttribute("principal")Principal principal){return ApiResponse.ok(dictionaries.types(principal));}
    @PostMapping("/platform/dictionaries") public ApiResponse<DictionaryType> saveType(@RequestAttribute("principal")Principal principal,@RequestBody DictionaryService.TypeInput input){return ApiResponse.ok(dictionaries.saveType(principal,input));}
    @GetMapping("/platform/dictionaries/{id}/items") public ApiResponse<List<DictionaryItem>> items(@RequestAttribute("principal")Principal principal,@PathVariable String id){return ApiResponse.ok(dictionaries.items(principal,id));}
    @PostMapping("/platform/dictionaries/items") public ApiResponse<DictionaryItem> saveItem(@RequestAttribute("principal")Principal principal,@RequestBody DictionaryService.ItemInput input){return ApiResponse.ok(dictionaries.saveItem(principal,input));}
    @DeleteMapping("/platform/dictionaries/{id}")
    public ApiResponse<?> deleteType(@RequestAttribute("principal") Principal principal,@PathVariable String id,@RequestParam long version){
        dictionaries.deleteType(principal,id,version);
        return ApiResponse.ok(null);
    }
    @DeleteMapping("/platform/dictionaries/items/{id}")
    public ApiResponse<?> deleteItem(@RequestAttribute("principal") Principal principal,@PathVariable String id,@RequestParam long version){
        dictionaries.deleteItem(principal,id,version);
        return ApiResponse.ok(null);
    }
    @GetMapping("/dictionaries/{code}") public ApiResponse<List<DictionaryItem>> options(@PathVariable String code,@RequestParam(defaultValue="false") boolean includeDisabled){return ApiResponse.ok(includeDisabled?dictionaries.entries(code):dictionaries.options(code));}
    @GetMapping("/roles") public ApiResponse<List<CatalogService.RoleView>> roles(@RequestAttribute("principal")Principal principal){return ApiResponse.ok(catalog.roles(principal));}
    @GetMapping("/workflow/role-options")
    public ApiResponse<List<CatalogService.RoleView>> workflowRoles(@RequestAttribute("principal") Principal p) {
        return ApiResponse.ok(catalog.workflowRoles(p));
    }
    @GetMapping("/roles/resources") public ApiResponse<List<Resource>> opened(@RequestAttribute("principal")Principal principal){return ApiResponse.ok(catalog.openedResources(principal));}
    @PutMapping("/roles/{id}/grants") public ApiResponse<Void> saveGrants(@RequestAttribute("principal")Principal principal,@PathVariable String id,@RequestBody CatalogService.GrantsInput input){catalog.saveGrants(principal,id,input);return ApiResponse.ok(null);}
    @PostMapping("/roles")
    public ApiResponse<String> saveRole(@RequestAttribute("principal") Principal p, @RequestBody TenantAccessService.RoleInput input) {
        return ApiResponse.ok(access.saveRole(p,input));
    }
    @GetMapping("/roles/accounts")
    public ApiResponse<List<TenantAccessService.Account>> accounts(@RequestAttribute("principal") Principal p) {
        return ApiResponse.ok(access.accounts(p));
    }
    @PostMapping("/roles/accounts")
    public ApiResponse<String> saveAccount(@RequestAttribute("principal") Principal p, @RequestBody TenantAccessService.AccountInput input) {
        return ApiResponse.ok(access.saveAccount(p,input));
    }
    @DeleteMapping("/roles/accounts/{id}")
    public ApiResponse<Void> deleteAccount(@RequestAttribute("principal") Principal p,@PathVariable String id) {
        access.deleteAccount(p,id);
        return ApiResponse.ok(null);
    }
    @PostMapping("/roles/accounts/{id}/reset-password")
    public ApiResponse<Void> resetPassword(@RequestAttribute("principal") Principal p,@PathVariable String id) {
        access.resetPassword(p,id);
        return ApiResponse.ok(null);
    }
}
