package com.relay.system.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.relay.system.auth.Principal;
import com.relay.system.common.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TenantAccessService {
    private final JdbcTemplate db;
    private final CatalogService catalog;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);

    public TenantAccessService(JdbcTemplate db, CatalogService catalog) {
        this.db = db;
        this.catalog = catalog;
    }

    public record RoleInput(String id, String name, boolean enabled, List<String> resourceKeys) {}
    public record Account(String id, String name, String username, boolean enabled, List<String> roleIds) {}
    public record AccountInput(String id, String name, String username, boolean enabled, List<String> roleIds,
              @JsonProperty(access=JsonProperty.Access.WRITE_ONLY) String password) {}

    private void check(Principal p, String permission) {
        if (p.platform()) throw ApiException.forbidden();
        catalog.require(p, permission);
    }

    private void lockCompany(Principal p) {
        db.queryForObject("SELECT code FROM sys_tenant WHERE code=? FOR UPDATE",String.class,p.tenantCode());
    }

    @Transactional
    public String saveRole(Principal p, RoleInput input) {
        check(p,"access:edit");
        lockCompany(p);
        CatalogService.requireText(input.name(), 100, "角色名称");
        String name = input.name().strip();
        boolean create = input.id()==null || input.id().isBlank();
        String id = create ? "R-"+UUID.randomUUID() : input.id();
        if (id.equals(p.tenantCode()+"-admin")) throw ApiException.bad("保留管理员角色不可修改");
        if (!create && !db.queryForList("SELECT role_id FROM sys_user_role WHERE user_id=? AND role_id=?",
                String.class,p.id(),id).isEmpty()) throw ApiException.bad("不能修改本人已关联的角色");
        if (!db.queryForList("SELECT id FROM sys_role WHERE tenant_code=? AND name=? AND id<>?",
                String.class,p.tenantCode(),name,id).isEmpty()) throw ApiException.conflict("角色名称重复");
        if (create) {
            db.update("INSERT INTO sys_role(id,tenant_code,name,enabled) VALUES(?,?,?,?)",id,p.tenantCode(),name,input.enabled());
        } else if (db.update("UPDATE sys_role SET name=?,enabled=? WHERE tenant_code=? AND id=?",
                name,input.enabled(),p.tenantCode(),id)!=1) throw ApiException.forbidden();
        catalog.saveGrants(p,id,new CatalogService.GrantsInput(input.resourceKeys()));
        catalog.audit(p,create?"ROLE_CREATE":input.enabled()?"ROLE_UPDATE":"ROLE_DISABLE",id);
        return id;
    }

    public List<Account> accounts(Principal p) {
        catalog.requireTenantManagementRead(p);
        Map<String,List<String>> links = new HashMap<>();
        db.query("""
                SELECT ur.user_id,r.id FROM sys_user_role ur JOIN sys_role r ON ur.role_id=r.id
                WHERE r.tenant_code=? ORDER BY r.name
                """, (RowCallbackHandler) row -> links.computeIfAbsent(row.getString(1),key->new ArrayList<>())
                .add(row.getString(2)),p.tenantCode());
        return db.query("""
                SELECT id,name,username,enabled FROM sys_user WHERE realm='enterprise' AND tenant_code=? AND deleted_at IS NULL ORDER BY name,id
                """, (r,n)->new Account(r.getString(1),r.getString(2),r.getString(3),r.getBoolean(4),
                links.getOrDefault(r.getString(1),List.of())),p.tenantCode());
    }

    @Transactional
    public String saveAccount(Principal p, AccountInput input) {
        check(p,input.id()==null || input.id().isBlank() ? "users:create" : "users:edit");
        lockCompany(p);
        CatalogService.requireText(input.name(),128,"姓名");
        String tenant = p.tenantCode(), reserved = tenant+"-admin";
        boolean create = input.id()==null || input.id().isBlank();
        String id = create ? UUID.randomUUID().toString() : input.id();
        Account old = create ? null : accounts(p).stream().filter(a->a.id().equals(id))
                .findFirst().orElseThrow(ApiException::forbidden);
        if (old!=null && (id.equals(p.id()) || old.roleIds().contains(reserved)))
            throw ApiException.bad("不能修改本人或保留管理员账号");
        var requested = new HashSet<>(input.roleIds()==null?List.<String>of():input.roleIds());
        var assignable = catalog.effective(p).stream().map(Resource::key).collect(Collectors.toSet());
        var available = catalog.openedResources(p).stream().map(Resource::key).collect(Collectors.toSet());
        Map<String,CatalogService.RoleView> roles = new HashMap<>();
        catalog.roles(p).forEach(r->roles.put(r.id(),r));
        var checkIds = new HashSet<>(requested);
        if (old!=null) checkIds.addAll(old.roleIds());
        for (String roleId : checkIds) {
            var role = roles.get(roleId);
            if (role==null || reserved.equals(roleId) || !assignable.containsAll(role.grants().stream()
                    .filter(available::contains).toList())) throw ApiException.forbidden();
            if (requested.contains(roleId) && !role.enabled() && (old==null || !old.roleIds().contains(roleId)))
                throw ApiException.bad("不能分配已停用角色");
        }
        if (create) {
            if (input.username()==null || !input.username().matches("[a-zA-Z0-9_.-]{3,64}"))
                throw ApiException.bad("登录账号需要 3 至 64 位字母、数字、点、下划线或短横线");
            if (input.password()==null || input.password().isBlank() || input.password().length()<8 ||
                    input.password().getBytes(StandardCharsets.UTF_8).length>72)
                throw ApiException.bad("初始密码至少 8 个字符，最多 72 字节");
            try {
                db.update("""
                    INSERT INTO sys_user(id,realm,tenant_code,username,name,password_hash,enabled)
                    VALUES(?,'enterprise',?,?,?,?,?)
                    """,id,tenant,input.username(),input.name().strip(),passwords.encode(input.password()),input.enabled());
            } catch (DuplicateKeyException conflict) {
                throw ApiException.conflict("本公司已有该登录账号");
            }
        } else {
            db.update("UPDATE sys_user SET name=?,enabled=? WHERE id=? AND tenant_code=? AND realm='enterprise' AND deleted_at IS NULL",
                    input.name().strip(),input.enabled(),id,tenant);
            db.update("DELETE FROM sys_user_role WHERE user_id=?",id);
            if (!input.enabled()) db.update("UPDATE auth_session SET status='REVOKED',revoked_reason='ACCOUNT_DISABLED' WHERE user_id=? AND tenant_code=?",id,tenant);
        }
        for (String roleId : requested) db.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(?,?)", id,roleId);
        catalog.audit(p,create?"ACCOUNT_CREATE":input.enabled()?"ACCOUNT_UPDATE":"ACCOUNT_DISABLE",id);
        catalog.bumpPermissions();
        return id;
    }

    private Account manageableAccount(Principal p, String id) {
        Account target = accounts(p).stream().filter(account -> account.id().equals(id))
                .findFirst().orElseThrow(ApiException::forbidden);
        if (id.equals(p.id()) || target.roleIds().contains(p.tenantCode()+"-admin"))
            throw ApiException.bad("不能操作本人或保留管理员账号");
        Set<String> assignable = catalog.effective(p).stream().map(Resource::key).collect(Collectors.toSet());
        Set<String> available = catalog.openedResources(p).stream().map(Resource::key).collect(Collectors.toSet());
        Map<String,CatalogService.RoleView> roles = new HashMap<>();
        catalog.roles(p).forEach(role -> roles.put(role.id(),role));
        for (String roleId : target.roleIds()) {
            var role = roles.get(roleId);
            if (role == null || !assignable.containsAll(role.grants().stream().filter(available::contains).toList()))
                throw ApiException.forbidden();
        }
        return target;
    }

    private void revokeAccountSessions(Principal p, String id, String reason) {
        db.update("UPDATE auth_session SET status='REVOKED',revoked_reason=? WHERE tenant_code=? AND user_id=? AND status='ACTIVE'",
                reason,p.tenantCode(),id);
        db.update("""
                UPDATE auth_refresh SET status='REVOKED' WHERE status='ACTIVE' AND sid IN
                (SELECT sid FROM auth_session WHERE tenant_code=? AND user_id=? AND status='REVOKED')
                """,p.tenantCode(),id);
    }

    @Transactional
    public void deleteAccount(Principal p, String id) {
        check(p,"users:delete");
        lockCompany(p);
        manageableAccount(p,id);
        if (db.update("""
                UPDATE sys_user SET deleted_at=CURRENT_TIMESTAMP,enabled=FALSE
                WHERE id=? AND tenant_code=? AND realm='enterprise' AND deleted_at IS NULL
                """,id,p.tenantCode()) != 1) throw ApiException.forbidden();
        revokeAccountSessions(p,id,"ACCOUNT_DELETED");
        catalog.audit(p,"ACCOUNT_DELETE",id);
        catalog.bumpPermissions();
    }

    @Transactional
    public void resetPassword(Principal p, String id) {
        check(p,"users:resetPassword");
        lockCompany(p);
        manageableAccount(p,id);
        if (db.update("""
                UPDATE sys_user SET password_hash=?
                WHERE id=? AND tenant_code=? AND realm='enterprise' AND deleted_at IS NULL
                """,passwords.encode("12345678"),id,p.tenantCode()) != 1) throw ApiException.forbidden();
        revokeAccountSessions(p,id,"PASSWORD_RESET");
        catalog.audit(p,"ACCOUNT_PASSWORD_RESET",id);
    }
}
