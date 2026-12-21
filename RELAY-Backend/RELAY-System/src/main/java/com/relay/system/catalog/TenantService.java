package com.relay.system.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.relay.system.auth.Principal;
import com.relay.system.common.ApiException;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

@Service
public class TenantService {
    private static final String PHONE = "[+0-9][0-9 -]{5,22}[0-9]";
    private final TenantMenuDefaults menuDefaults;
    private final JdbcTemplate jdbc;
    private final CatalogService catalog;
    private final DictionaryService dictionaries;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);

    public TenantService(JdbcTemplate jdbc, CatalogService catalog, DictionaryService dictionaries, TenantMenuDefaults menuDefaults) {
        this.menuDefaults = menuDefaults;
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.dictionaries = dictionaries;
    }

    public record Input(
            @NotBlank @Size(max=160) String name, @Size(max=64) String shortName,
            @NotBlank @Pattern(regexp="[A-Za-z0-9]{18}") String uscc,
            @NotBlank @Pattern(regexp="有限责任公司|股份有限公司|合伙企业|其他") String entity,
            @NotBlank @Size(max=100) String industry, @NotBlank @Size(max=64) String legal,
            @PastOrPresent LocalDate founded, @PositiveOrZero @Digits(integer=14,fraction=2) BigDecimal capital,
            @NotBlank @Size(max=128) String region, @NotBlank @Size(max=255) String address,
            @Size(max=255) String office, @NotBlank @Size(max=64) String contact,
            @NotBlank @Pattern(regexp=PHONE) String tel, @Email @Size(max=128) String email,
            @NotBlank @Size(max=64) String admin, @NotBlank @Pattern(regexp="1[3-9][0-9]{9}") String adminPhone,
            @NotBlank @Email @Size(max=128) String adminMail,
            @NotBlank @Pattern(regexp="[A-Za-z0-9_.-]{3,64}") String username,
            @JsonProperty(access=JsonProperty.Access.WRITE_ONLY) @NotBlank @Size(min=8,max=72) String password,
            @Size(max=160) String invoice, @Size(max=128) String bank,
            @Pattern(regexp="(?:[0-9]{8,32})?") String account, @Email @Size(max=128) String billing,
            @Size(max=255) String billAddress, @Size(max=64) String finance,
            @NotBlank @Pattern(regexp="标准版|专业版|企业版") String plan,
            @NotNull @PastOrPresent LocalDate start, @NotNull @FutureOrPresent LocalDate expiry,
            @NotNull @Min(32) @Max(100000) Integer quota, @NotNull @Min(0) @Max(100000) Integer aiLimit,
            @Size(max=80) String contract, @Size(max=500) String remark) {}

    public record Summary(String code, String name, boolean enabled, String industry, String admin,
                          String username, String plan, LocalDate start, LocalDate expiry, Integer quota,
                          Integer aiLimit, boolean expired) {}
    public record Created(String code, String name, String username) {}

    public List<Summary> list(Principal principal) {
        catalog.platform(principal, "tenants:read");
        return jdbc.query("""
                SELECT t.code,t.name,t.enabled,p.industry,p.admin_name,p.admin_username,p.service_plan,
                       p.start_date,p.expiry,p.quota,p.ai_limit,p.expiry < CURRENT_DATE
                FROM sys_tenant t LEFT JOIN sys_tenant_profile p ON p.tenant_code=t.code
                ORDER BY t.updated_at DESC,t.code
                """, (rs,n) -> new Summary(rs.getString(1),rs.getString(2),rs.getBoolean(3),
                rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),
                rs.getObject(8,LocalDate.class),rs.getObject(9,LocalDate.class),
                rs.getObject(10,Integer.class),rs.getObject(11,Integer.class),rs.getBoolean(12)));
    }

    @Transactional
    public Created create(Principal principal, Input f) {
        catalog.platform(principal, "tenants:create");
        if (f.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw ApiException.bad("初始密码不得超过 72 字节");
        List<DictionaryItem> industries = dictionaries.options("industry");
        if (!industries.isEmpty() && industries.stream().noneMatch(i -> i.value().equals(f.industry())))
            throw ApiException.bad("请选择已启用的行业");
        String code = "T" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String name = f.name().strip();
        String uscc = f.uscc().toUpperCase(Locale.ROOT);
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM sys_tenant WHERE name=?)", Boolean.class, name)))
            throw ApiException.conflict("公司名称已存在");
        String hash = passwords.encode(f.password());
        try {
            jdbc.update("INSERT INTO sys_tenant(code,name,enabled) VALUES(?,?,TRUE)", code, name);
            jdbc.update("""
                    INSERT INTO sys_tenant_profile(tenant_code,company_name,short_name,uscc,entity,industry,
                        legal,founded,capital,region,address,office,contact,tel,email,admin_name,admin_phone,
                        admin_mail,admin_username,invoice,bank,bank_account,billing,bill_address,finance,
                        service_plan,start_date,expiry,quota,ai_limit,contract,remark)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, code,name,f.shortName(),uscc,f.entity(),f.industry(),f.legal(),f.founded(),f.capital(),
                    f.region(),f.address(),f.office(),f.contact(),f.tel(),f.email(),f.admin(),f.adminPhone(),
                    f.adminMail(),f.username(),CatalogService.blankToNull(f.invoice()) == null ? name : f.invoice(),
                    f.bank(),f.account(),f.billing(),f.billAddress(),f.finance(),f.plan(),f.start(),f.expiry(),
                    f.quota(),f.aiLimit(),f.contract(),f.remark());
        } catch (DuplicateKeyException ex) {
            throw ApiException.conflict("公司名称或统一社会信用代码已存在");
        }
        String userId = UUID.randomUUID().toString();
        String roleId = code + "-admin";
        jdbc.update("""
                INSERT INTO sys_user(id,realm,tenant_code,username,name,password_hash,enabled)
                VALUES(?,'enterprise',?,?,?,?,TRUE)
                """, userId,code,f.username(),f.admin(),hash);
        jdbc.update("INSERT INTO sys_role(id,tenant_code,name) VALUES(?,?,'租户管理员')",roleId,code);
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES(?,?)",userId,roleId);
        menuDefaults.apply(code, menuDefaults.keys());
        catalog.audit(principal,"TENANT_CREATE",code);
        return new Created(code,name,f.username());
    }
}
