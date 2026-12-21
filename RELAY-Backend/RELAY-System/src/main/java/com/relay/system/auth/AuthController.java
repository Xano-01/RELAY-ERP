package com.relay.system.auth;

import com.relay.system.catalog.CatalogService;
import com.relay.system.common.ApiException;
import com.relay.system.common.ApiResponse;
import com.relay.system.config.AuthProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.Duration;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final String COOKIE = "__Secure-erp_rt";
    private static final String DEV_COOKIE = "relay_local_rt";
    private final AuthService auth;
    private final CatalogService catalog;
    private final AuthProperties config;

    public AuthController(AuthService auth, CatalogService catalog, AuthProperties config) {
        this.auth = auth;
        this.catalog = catalog;
        this.config = config;
    }

    private void browser(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        boolean webClient = "web".equals(request.getHeader("X-Relay-Client"));
        if (origin != null && config.allowedOrigins().contains(origin) && webClient) return;

        // Local API clients do not send the browser Origin / Fetch Metadata headers.
        // This exception is explicitly limited to the loopback-only HTTP development profile.
        if (localConnection(request)) {
            String fetchSite = request.getHeader("Sec-Fetch-Site");
            boolean directApiClient = fetchSite == null && request.getHeader("Referer") == null;
            boolean sameOriginBrowser = webClient && "same-origin".equals(fetchSite);
            boolean trustedLocalOrigin = origin == null || config.allowedOrigins().contains(origin)
                    || sameBackendOrigin(request, origin)
                    || (sameOriginBrowser && isLoopbackHttpOrigin(origin));
            if (trustedLocalOrigin && (directApiClient || sameOriginBrowser)) return;
        }
        throw new ApiException(403, "AUTH.ORIGIN.DENIED", "请求来源不受信任");
    }

    private boolean localConnection(HttpServletRequest request) {
        return config.localHttpCookie() && isLoopback(request.getRemoteAddr()) && isLoopback(request.getServerName());
    }

    private boolean isLoopback(String host) {
        return host != null && Set.of("127.0.0.1", "localhost", "::1", "[::1]", "0:0:0:0:0:0:0:1", "::ffff:127.0.0.1")
                .contains(host.toLowerCase(java.util.Locale.ROOT));
    }

    private URI parseOrigin(String origin) {
        if (origin == null) return null;
        try {
            URI uri = URI.create(origin);
            if (uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || uri.getPath() == null || !uri.getPath().isEmpty()) return null;
            return uri;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private boolean isLoopbackHttpOrigin(String origin) {
        URI uri = parseOrigin(origin);
        return uri != null && "http".equals(uri.getScheme()) && isLoopback(uri.getHost()) && uri.getPort() > 0;
    }

    private boolean sameBackendOrigin(HttpServletRequest request, String origin) {
        URI uri = parseOrigin(origin);
        return uri != null && "http".equals(uri.getScheme()) && isLoopback(uri.getHost())
                && uri.getPort() == request.getServerPort();
    }

    private boolean localHttp(HttpServletRequest request) {
        if (!localConnection(request)) return false;
        String origin = request.getHeader("Origin");
        if (origin == null) return true;
        URI uri = parseOrigin(origin);
        return uri != null && "http".equals(uri.getScheme()) && isLoopback(uri.getHost());
    }

    private String cookieName(HttpServletRequest request) { return localHttp(request) ? DEV_COOKIE : COOKIE; }

    private String refreshCookie(HttpServletRequest request) {
        if (request.getCookies() == null) return null;
        String name = cookieName(request);
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) return cookie.getValue();
        }
        return null;
    }

    private ResponseCookie cookie(HttpServletRequest request, String value, long seconds) {
        return ResponseCookie.from(cookieName(request), value)
                .httpOnly(true)
                .secure(!localHttp(request))
                .sameSite("Strict")
                .path("/api/v1/auth/session")
                .maxAge(Duration.ofSeconds(seconds))
                .build();
    }

    private ResponseEntity<ApiResponse<AuthService.SessionResponse>> reply(HttpServletRequest request, AuthService.Tokens tokens) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, cookie(request, tokens.refreshToken(), tokens.remainingSeconds()).toString())
                .body(ApiResponse.ok(tokens.session()));
    }

    @PostMapping(value = "/session/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AuthService.SessionResponse>> login(@RequestBody AuthService.Credentials credentials, HttpServletRequest request) {
        browser(request);
        return reply(request, auth.login(credentials, request.getRemoteAddr(), refreshCookie(request)));
    }

    @PostMapping(value = "/session/refresh", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<AuthService.SessionResponse>> refresh(HttpServletRequest request) {
        browser(request);
        return reply(request, auth.rotate(refreshCookie(request)));
    }

    @PostMapping(value = "/session/logout", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        browser(request);
        auth.logout(refreshCookie(request));
        return ResponseEntity.noContent()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, cookie(request, "", 0).toString())
                .build();
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<CatalogService.Identity>> me(@RequestAttribute("principal") Principal principal) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(ApiResponse.ok(catalog.identity(principal)));
    }
}


