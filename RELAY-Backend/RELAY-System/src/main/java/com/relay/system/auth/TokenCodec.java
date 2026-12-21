package com.relay.system.auth;

import com.relay.system.common.ApiException;
import com.relay.system.config.AuthProperties;
import io.jsonwebtoken.*;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.time.Instant;
import java.util.*;

@Component
public class TokenCodec {
    private static final String KID="relay-system-v1";
    private final AuthProperties config;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final byte[] digestKey;
    private final SecureRandom random=new SecureRandom();
    public TokenCodec(AuthProperties config) throws Exception {
        this.config=config;
        Path file=config.keysFile().toAbsolutePath(); Files.createDirectories(file.getParent());
        if (!Files.exists(file)) {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
            KeyPair pair=generator.generateKeyPair(); byte[] hmac=new byte[32];random.nextBytes(hmac);
            Properties properties=new Properties();
            properties.setProperty("private",Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
            properties.setProperty("public",Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
            properties.setProperty("digest",Base64.getEncoder().encodeToString(hmac));
            try(OutputStream out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)){properties.store(out,"RELAY local session keys");}
            catch(FileAlreadyExistsException ignored){/* Another process created keys first. */}
        }
        Properties properties=new Properties(); try(InputStream in=Files.newInputStream(file)){properties.load(in);}
        KeyFactory factory=KeyFactory.getInstance("RSA");
        privateKey=factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(properties.getProperty("private"))));
        publicKey=factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(properties.getProperty("public"))));
        digestKey=Base64.getDecoder().decode(properties.getProperty("digest"));
    }
    public String refreshToken() { byte[] bytes=new byte[32];random.nextBytes(bytes);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    public String digest(String token) {
        try {Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(digestKey,"HmacSHA256"));return HexFormat.of().formatHex(mac.doFinal(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(GeneralSecurityException e){throw new IllegalStateException("令牌摘要初始化失败",e);}
    }
    private String audience(String realm) { return "relay-"+realm; }
    public String access(Principal principal,long permissionVersion,long expiresAt) {
        long now=Instant.now().getEpochSecond();
        return Jwts.builder().setHeaderParam("kid",KID).setIssuer(config.issuer()).setAudience(audience(principal.realm()))
                .setSubject(principal.id()).setId(UUID.randomUUID().toString()).setIssuedAt(new Date(now*1000))
                .setNotBefore(new Date(now*1000)).setExpiration(new Date(expiresAt*1000)).claim("typ","access")
                .claim("sid",principal.sid()).claim("realm",principal.realm()).claim("tid",principal.tenantCode())
                .claim("pv",permissionVersion).signWith(privateKey,SignatureAlgorithm.RS256).compact();
    }
    public Claims verify(String value) {
        try {
            Jws<Claims> jwt=Jwts.parserBuilder().requireIssuer(config.issuer()).setSigningKey(publicKey).build().parseClaimsJws(value);
            check(jwt.getHeader(),jwt.getBody()); return jwt.getBody();
        } catch(ExpiredJwtException e) {check(e.getHeader(),e.getClaims());throw new ApiException(401,"AUTH.AT.EXPIRED","访问令牌已过期");}
        catch(JwtException | IllegalArgumentException e) {throw invalid();}
    }
    private void check(Header<?> header,Claims claims) {
        String realm=claims.get("realm",String.class);
        if(!"RS256".equals(header.get("alg")) || !KID.equals(header.get("kid")) || !Set.of("enterprise","platform").contains(Objects.toString(realm,""))
                || !audience(realm).equals(claims.getAudience()) || !"access".equals(claims.get("typ",String.class))
                || claims.getSubject()==null || claims.get("sid",String.class)==null || claims.get("tid",String.class)==null
                || !(claims.get("pv") instanceof Number) || claims.getExpiration()==null || claims.getNotBefore()==null) throw invalid();
    }
    public static ApiException invalid() { return new ApiException(401,"AUTH.AT.INVALID","登录状态无效，请重新登录"); }
}


