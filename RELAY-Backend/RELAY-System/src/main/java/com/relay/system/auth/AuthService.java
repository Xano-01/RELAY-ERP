package com.relay.system.auth;

import com.relay.system.catalog.CatalogService;
import com.relay.system.common.ApiException;
import com.relay.system.config.AuthProperties;
import io.jsonwebtoken.Claims;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.util.*;

@Service
public class AuthService {
    public record Credentials(String scope,String tenantCode,String username,String password) {}
    public record SessionResponse(String accessToken,long expiresIn,String sessionId,long permissionVersion) {}
    public record Tokens(SessionResponse session,String refreshToken,long remainingSeconds) {}
    private record User(String id,String realm,String tenantCode,String username,String name,String passwordHash,boolean enabled,String tenantName,boolean tenantEnabled) {}
    private record Session(String sid,String userId,String realm,String tenantCode,long round,String status,long expiresAt) {}
    private record Refresh(String sid,long round,String status,long expiresAt) {}
    private record Outcome(Tokens tokens,ApiException error) {}
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final TokenCodec codec;
    private final CatalogService catalog;
    private final AuthProperties config;
    private final BCryptPasswordEncoder passwords=new BCryptPasswordEncoder(12);
    private final String dummyHash=passwords.encode(UUID.randomUUID().toString());
    public AuthService(JdbcTemplate jdbc,TransactionTemplate tx,TokenCodec codec,CatalogService catalog,AuthProperties config) {this.jdbc=jdbc;this.tx=tx;this.codec=codec;this.catalog=catalog;this.config=config;}
    private static long now() { return Instant.now().getEpochSecond(); }
    private static <T> T first(List<T> values) { return values.isEmpty()?null:values.getFirst(); }
    private User user(String where,Object... parameters) {
        return first(jdbc.query("SELECT u.id,u.realm,u.tenant_code,u.username,u.name,u.password_hash,u.enabled,COALESCE(t.name,'RELAY 平台'),CASE WHEN u.realm='platform' THEN TRUE ELSE COALESCE(t.enabled,FALSE) AND (p.expiry IS NULL OR CURRENT_DATE BETWEEN p.start_date AND p.expiry) END FROM sys_user u LEFT JOIN sys_tenant t ON t.code=u.tenant_code LEFT JOIN sys_tenant_profile p ON p.tenant_code=t.code WHERE u.deleted_at IS NULL AND "+where,
                (rs,n)->new User(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getBoolean(7),rs.getString(8),rs.getBoolean(9)),parameters));
    }
    private boolean active(User user) {return user!=null&&user.enabled()&&user.tenantEnabled();}
    private Principal principal(User user,String sid) {return new Principal(user.id(),user.name(),user.username(),user.realm(),user.tenantCode(),user.tenantName(),sid);}
    private Session session(String sid,boolean lock) {
        return first(jdbc.query("SELECT sid,user_id,realm,tenant_code,refresh_round,status,expires_at FROM auth_session WHERE sid=?"+(lock?" FOR UPDATE":""),
                (rs,n)->new Session(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getString(6),rs.getLong(7)),sid));
    }
    private Refresh refresh(String digest, boolean lock) {
        return first(jdbc.query("SELECT sid,round_no,status,expires_at FROM auth_refresh WHERE digest=?"+(lock?" FOR UPDATE":""),(rs,n)->new Refresh(rs.getString(1),rs.getLong(2),rs.getString(3),rs.getLong(4)),digest));
    }
    private static ApiException unauthorized(String code,String message){return new ApiException(401,code,message);}
    private static ApiException revoked(){return unauthorized("AUTH.SESSION.REVOKED","会话已失效，请重新登录");}
    private static ApiException invalidRefresh(){return unauthorized("AUTH.RT.INVALID","会话已失效，请重新登录");}
    public Tokens login(Credentials input,String remoteAddress,String currentRefresh) {
        String scope=Objects.toString(input.scope(),"");String tenant="platform".equals(scope)?"":Objects.toString(input.tenantCode(),"").trim();String username=Objects.toString(input.username(),"").trim();String password=Objects.toString(input.password(),"");
        if(!Set.of("platform","enterprise").contains(scope)||username.isBlank()||username.length()>64||tenant.length()>64||password.isBlank()||password.length()>72) throw unauthorized("AUTH.LOGIN.INVALID","账号、租户或密码不正确");
        String throttle=codec.digest(scope+"|"+tenant+"|"+username+"|"+remoteAddress);
        long time=now();
        jdbc.update("INSERT INTO auth_login_attempt(attempt_key,attempts,window_expires_at) VALUES(?,1,?) ON DUPLICATE KEY UPDATE attempts=IF(window_expires_at<=?,1,attempts+1),window_expires_at=IF(window_expires_at<=?,VALUES(window_expires_at),window_expires_at)",throttle,time+300,time,time);
        Integer attempts=jdbc.queryForObject("SELECT attempts FROM auth_login_attempt WHERE attempt_key=?",Integer.class,throttle);
        if(attempts!=null&&attempts>10)throw new ApiException(429,"AUTH.RATE.LIMITED","登录尝试过多，请稍后重试");
        User user=user("u.realm=? AND u.tenant_code=? AND u.username=?",scope,tenant,username);
        boolean valid=passwords.matches(password,user==null?dummyHash:user.passwordHash());
        if(!valid||!active(user))throw unauthorized("AUTH.LOGIN.INVALID","账号、租户或密码不正确");
        return tx.execute(status->{
            // Serialize password verification with administrator reset/delete operations.
            String lockedHash=first(jdbc.queryForList(
                    "SELECT password_hash FROM sys_user WHERE id=? AND enabled=TRUE AND deleted_at IS NULL FOR UPDATE",
                    String.class,user.id()));
            if(!Objects.equals(lockedHash,user.passwordHash()))throw unauthorized("AUTH.LOGIN.INVALID","账号、租户或密码不正确");
            User fresh=user("u.id=?",user.id());if(!active(fresh)||!fresh.passwordHash().equals(user.passwordHash()))throw unauthorized("AUTH.LOGIN.INVALID","账号、租户或密码不正确");
            if(currentRefresh!=null&&!currentRefresh.isBlank()) revokeByRefresh(currentRefresh,"NEW_LOGIN");
            String sid=UUID.randomUUID().toString(), token=codec.refreshToken();long expiresAt=now()+config.refreshSeconds();
            jdbc.update("INSERT INTO auth_session(sid,user_id,realm,tenant_code,refresh_round,status,expires_at,created_at) VALUES(?,?,?,?,0,'ACTIVE',?,?)",sid,user.id(),scope,tenant,expiresAt,now());
            jdbc.update("INSERT INTO auth_refresh(digest,sid,round_no,status,expires_at) VALUES(?,?,0,'ACTIVE',?)",codec.digest(token),sid,expiresAt);
            jdbc.update("DELETE FROM auth_login_attempt WHERE attempt_key=?",throttle);
            Principal principal=principal(fresh,sid);catalog.audit(principal,"LOGIN",sid);return issue(principal,token,expiresAt);
        });
    }
    private Tokens issue(Principal principal,String refresh,long expiresAt){
        long time=now(),accessExpires=Math.min(expiresAt,time+config.accessSeconds()),version=catalog.permissionVersion();
        return new Tokens(new SessionResponse(codec.access(principal,version,accessExpires),Math.max(1,accessExpires-time),principal.sid(),version),refresh,Math.max(1,expiresAt-time));
    }
    public Tokens rotate(String token){
        if(token==null||token.isBlank())throw invalidRefresh();String digest=codec.digest(token);
        Outcome result=tx.execute(status->{
            Refresh hint=refresh(digest,false);if(hint==null)return new Outcome(null,invalidRefresh());
            Session session=session(hint.sid(),true);Refresh current=refresh(digest,true);
            if(session==null||current==null||!"ACTIVE".equals(session.status())||session.expiresAt()<=now())return new Outcome(null,revoked());
            if("USED".equals(current.status())){revoke(session,"REFRESH_REUSE");User reused=user("u.id=?",session.userId());if(reused!=null)catalog.audit(principal(reused,session.sid()),"REFRESH_REUSE",session.sid());return new Outcome(null,revoked());}
            if(!"ACTIVE".equals(current.status())||current.round()!=session.round()||current.expiresAt()<=now())return new Outcome(null,invalidRefresh());
            User user=user("u.id=?",session.userId());
            if(!active(user)||!session.realm().equals(user.realm())||!session.tenantCode().equals(user.tenantCode())){revoke(session,"ACCOUNT_UNAVAILABLE");return new Outcome(null,revoked());}
            String next=codec.refreshToken(),nextDigest=codec.digest(next);
            if(jdbc.update("UPDATE auth_refresh SET status='USED',replaced_by=? WHERE digest=? AND status='ACTIVE'",nextDigest,digest)!=1)throw ApiException.conflict("刷新令牌状态已变化");
            jdbc.update("INSERT INTO auth_refresh(digest,sid,round_no,status,expires_at) VALUES(?,?,?,'ACTIVE',?)",nextDigest,session.sid(),session.round()+1,session.expiresAt());
            jdbc.update("UPDATE auth_session SET refresh_round=refresh_round+1 WHERE sid=?",session.sid());
            return new Outcome(issue(principal(user,session.sid()),next,session.expiresAt()),null);
        });
        if(result==null||result.error()!=null)throw result==null?invalidRefresh():result.error();return result.tokens();
    }
    private void revoke(Session session,String reason){
        jdbc.update("UPDATE auth_session SET status='REVOKED',revoked_reason=? WHERE sid=?",reason,session.sid());
        jdbc.update("UPDATE auth_refresh SET status='REVOKED' WHERE sid=? AND status='ACTIVE'",session.sid());
    }
    private void revokeByRefresh(String token,String reason){
        Refresh refresh=refresh(codec.digest(token),false);if(refresh==null)return;Session session=session(refresh.sid(),true);
        if(session!=null&&"ACTIVE".equals(session.status())){revoke(session,reason);User user=user("u.id=?",session.userId());if(user!=null)catalog.audit(principal(user,session.sid()),reason,session.sid());}
    }
    public void logout(String token){if(token==null||token.isBlank())return;tx.executeWithoutResult(status->revokeByRefresh(token,"LOGOUT"));}
    private record AccessState(Session session,User user,long permissionVersion) {}

    private AccessState accessState(String sid) {
        // Read revocation, account state and permission version from the same database snapshot.
        return first(jdbc.query("""
                SELECT s.sid,s.user_id,s.realm,s.tenant_code,s.refresh_round,s.status,s.expires_at,
                       u.id,u.realm,u.tenant_code,u.username,u.name,u.enabled,
                       COALESCE((SELECT t.name FROM sys_tenant t WHERE t.code=u.tenant_code),'RELAY 平台'),
                       CASE WHEN u.realm='platform' THEN TRUE ELSE
                           EXISTS(SELECT 1 FROM sys_tenant t WHERE t.code=u.tenant_code AND t.enabled=TRUE)
                           AND COALESCE((SELECT COALESCE(CURRENT_DATE BETWEEN p.start_date AND p.expiry,FALSE)
                                         FROM sys_tenant_profile p WHERE p.tenant_code=u.tenant_code AND p.expiry IS NOT NULL),TRUE)
                       END,
                       COALESCE((SELECT m.meta_value FROM sys_meta m WHERE m.meta_key='permission_version'),0)
                FROM auth_session s LEFT JOIN sys_user u ON u.id=s.user_id AND u.deleted_at IS NULL
                WHERE s.sid=?
                """,(row,index)->{
            var session=new Session(row.getString(1),row.getString(2),row.getString(3),row.getString(4),
                    row.getLong(5),row.getString(6),row.getLong(7));
            String userId=row.getString(8);
            var user=userId==null?null:new User(userId,row.getString(9),row.getString(10),row.getString(11),
                    row.getString(12),null,row.getBoolean(13),row.getString(14),row.getBoolean(15));
            return new AccessState(session,user,row.getLong(16));
        },sid));
    }

    public Principal authenticate(String accessToken){
        Claims claims=codec.verify(accessToken);
        String sid=claims.get("sid",String.class);
        var state=accessState(sid);
        if(state==null||!"ACTIVE".equals(state.session().status())||state.session().expiresAt()<=now())throw revoked();
        var session=state.session();
        if(!session.userId().equals(claims.getSubject())||!session.realm().equals(claims.get("realm",String.class))
                ||!session.tenantCode().equals(claims.get("tid",String.class)))throw TokenCodec.invalid();
        var user=state.user();
        if(!active(user)||!user.realm().equals(session.realm())||!user.tenantCode().equals(session.tenantCode()))throw revoked();
        if(((Number)claims.get("pv")).longValue()!=state.permissionVersion())
            throw unauthorized("AUTH.PV.CHANGED","授权已变更，请刷新会话");
        return new Principal(user.id(),user.name(),user.username(),user.realm(),user.tenantCode(),user.tenantName(),sid,state.permissionVersion());
    }
}
