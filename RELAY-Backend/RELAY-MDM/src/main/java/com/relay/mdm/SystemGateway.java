package com.relay.mdm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.time.Duration;
import java.util.*;

@Component
public class SystemGateway {
    public record Actor(String tenant,String id,String name,Set<String> permissions,String authorization) {
        void require(String permission) { if(!permissions.contains(permission))throw MdmException.forbidden(); }
        boolean can(String permission){return permissions.contains(permission);}
    }
    public record DictOption(String value,String label,boolean enabled) {}
    private final RestClient client;
    private final ObjectMapper mapper;
    public SystemGateway(@Value("${relay.system-url}")String url,ObjectMapper mapper) {
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(4));
        factory.setReadTimeout(Duration.ofSeconds(15));
        client=RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.mapper=mapper;
    }
    private JsonNode get(String path,String auth) {
        try {
            var response=client.get().uri(path).header(HttpHeaders.AUTHORIZATION,auth).retrieve().body(JsonNode.class);
            if(response==null||response.path("code").asInt(-1)!=0)
                throw new MdmException(503,"MDM.SYSTEM.UNAVAILABLE","系统服务返回异常");
            return response.path("data");
        } catch(RestClientResponseException e) {
            try {
                JsonNode body=mapper.readTree(e.getResponseBodyAsString());
                throw new MdmException(e.getStatusCode().value(),body.path("code").asText("MDM.SYSTEM.ERROR"),body.path("message").asText("系统服务请求失败"));
            } catch(com.fasterxml.jackson.core.JsonProcessingException ignored) {
                throw new MdmException(503,"MDM.SYSTEM.UNAVAILABLE","系统服务暂不可用");
            }
        } catch(ResourceAccessException e) {
            throw new MdmException(503,"MDM.SYSTEM.UNAVAILABLE","系统服务暂不可用");
        }
    }
    public Actor authenticate(String authorization) {
        if(authorization==null||!authorization.startsWith("Bearer "))
            throw new MdmException(401,"AUTH.AT.INVALID","请先登录");
        var me=get("/api/v1/auth/me",authorization);
        if(!"enterprise".equals(me.path("scope").asText())||me.path("tenantCode").asText().isBlank())throw MdmException.forbidden();
        Set<String> permissions=new HashSet<>();
        me.path("permissions").forEach(value->permissions.add(value.asText()));
        return new Actor(me.path("tenantCode").asText(),me.path("id").asText(),me.path("name").asText(),permissions,authorization);
    }
    public List<DictOption> dictionary(Actor actor,String code) {
        List<DictOption> result=new ArrayList<>();
        get("/api/v1/dictionaries/"+code+"?includeDisabled=true",actor.authorization()).forEach(item->
                result.add(new DictOption(item.path("value").asText(),item.path("label").asText(),item.path("enabled").asBoolean())));
        return result;
    }
    public String activeDictionaryValue(Actor actor,String type,String value) {
        return dictionary(actor,type).stream().filter(item->item.enabled()&&item.value().equals(value))
                .findFirst().orElseThrow(()->MdmException.bad("请选择启用的字典值（"+type+"）")).label();
    }
}
