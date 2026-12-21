package com.relay.system.config;

import com.relay.system.auth.AuthService;
import com.relay.system.auth.TokenCodec;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AuthService auth;
    public WebConfig(AuthService auth){this.auth=auth;}
    @Override public void addInterceptors(InterceptorRegistry registry){
        registry.addInterceptor(new HandlerInterceptor(){
            @Override public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler){
                response.setHeader("Cache-Control","no-store");
                String authorization=request.getHeader("Authorization");
                if(authorization==null||!authorization.startsWith("Bearer "))throw TokenCodec.invalid();
                request.setAttribute("principal",auth.authenticate(authorization.substring(7)));return true;
            }
        }).addPathPatterns("/api/v1/**").excludePathPatterns("/api/v1/auth/session/login","/api/v1/auth/session/refresh","/api/v1/auth/session/logout","/api/v1/health");
    }
}
