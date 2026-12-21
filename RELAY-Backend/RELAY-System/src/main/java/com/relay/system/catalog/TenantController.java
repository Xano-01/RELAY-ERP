package com.relay.system.catalog;

import com.relay.system.auth.Principal;
import com.relay.system.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/platform/tenants")
public class TenantController {
    private final TenantService tenants;

    public TenantController(TenantService tenants) {
        this.tenants = tenants;
    }

    @GetMapping
    public ApiResponse<List<TenantService.Summary>> list(@RequestAttribute("principal") Principal principal) {
        return ApiResponse.ok(tenants.list(principal));
    }

    @PostMapping
    public ApiResponse<TenantService.Created> create(@RequestAttribute("principal") Principal principal,
                                                       @Valid @RequestBody TenantService.Input input) {
        return ApiResponse.ok(tenants.create(principal, input));
    }
}
