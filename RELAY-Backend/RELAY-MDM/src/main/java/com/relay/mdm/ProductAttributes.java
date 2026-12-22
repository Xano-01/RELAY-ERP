package com.relay.mdm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.stream.Collectors;

import static com.relay.mdm.MdmStore.*;

@Service
class ProductAttributes {
    record Catalog(Map<String,Map<String,Object>> types, Map<String,Map<String,Object>> values) {}
    private final MdmStore store;
    ProductAttributes(MdmStore store){this.store=store;}

    Catalog catalog(String tenant){
        var types=store.rows("SELECT id,code,name,enabled FROM mdm_attribute WHERE tenant_code=:tenant AND deleted_at IS NULL",map("tenant",tenant));
        var values=store.rows("SELECT id,code,name,enabled,attribute_id FROM mdm_attribute_value WHERE tenant_code=:tenant AND deleted_at IS NULL",map("tenant",tenant));
        return new Catalog(index(types),index(values));
    }
    private static Map<String,Map<String,Object>> index(List<Map<String,Object>> rows){
        return rows.stream().collect(Collectors.toMap(row->str(row,"id"),row->row,(a,b)->a,LinkedHashMap::new));
    }
    Map<String,List<Map<String,Object>>> assigned(String tenant,List<String> skuIds){
        if(skuIds.isEmpty())return Map.of();
        var links=store.rows("""
                SELECT a.sku_id,a.attribute_id,a.value_id,v.name AS value_name
                FROM mdm_sku_attribute a JOIN mdm_attribute_value v ON v.tenant_code=a.tenant_code AND v.id=a.value_id
                WHERE a.tenant_code=:tenant AND a.sku_id IN (:ids) ORDER BY a.attribute_id
                """,map("tenant",tenant,"ids",skuIds));
        var types=store.index("mdm_attribute",tenant,store.ids(links,"attributeId"),"id,name");
        Map<String,List<Map<String,Object>>> result=new HashMap<>();
        for(var link:links){
            var type=types.get(str(link,"attributeId"));
            if(type!=null)result.computeIfAbsent(str(link,"skuId"),key->new ArrayList<>())
                    .add(map("attributeId",str(link,"attributeId"),"valueId",str(link,"valueId"),
                            "attributeName",str(type,"name"),"valueName",str(link,"valueName")));
        }
        return result;
    }
    List<Map<String,Object>> resolve(Catalog catalog,Map<String,Object> input,Map<String,Object> old){
        Object previous=old==null?List.of():old.getOrDefault("attributes",List.of());
        Object submitted=input.getOrDefault("attributes",previous);
        if(!(submitted instanceof List<?> rows)||rows.size()>30)throw MdmException.bad("最多选择30个辅助属性");
        Set<String> seen=new HashSet<>();
        Set<String> previousSelections=new HashSet<>();
        if(previous instanceof List<?> oldRows)for(Object item:oldRows){
            if(item instanceof Map<?,?> row)previousSelections.add(row.get("attributeId")+":"+row.get("valueId"));
        }
        List<Map<String,Object>> result=new ArrayList<>();
        for(Object item:rows){
            if(!(item instanceof Map<?,?> row))throw MdmException.bad("辅助属性格式不正确");
            String attributeId=Objects.toString(row.get("attributeId"),"");
            String valueId=Objects.toString(row.get("valueId"),"");
            var attribute=catalog.types().get(attributeId);
            var value=catalog.values().get(valueId);
            if(attribute==null||value==null||!attributeId.equals(str(value,"attributeId"))||!seen.add(attributeId))
                throw MdmException.bad("请选择有效且不重复的辅助属性");
            if((!bool(attribute,"enabled")||!bool(value,"enabled"))&&!previousSelections.contains(attributeId+":"+valueId))
                throw MdmException.bad("辅助属性或属性值已停用");
            result.add(map("attributeId",attributeId,"valueId",valueId,"attributeName",str(attribute,"name"),"valueName",str(value,"name")));
        }
        return result;
    }
    List<String> readTypeIds(Object stored) {
        if (stored == null) return List.of();
        try {
            return store.json.readValue(stored.toString(), new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored product attribute types", e);
        }
    }

    String writeTypeIds(List<String> ids) {
        try {
            return store.json.writeValueAsString(ids);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    List<String> resolveTypes(Catalog catalog, Map<String,Object> input, List<String> previous,
                              List<Map<String,Object>> skuSelections) {
        if (!input.containsKey("attributeTypeIds")) {
            // Older imports can assign values directly.
            var inferred = new LinkedHashSet<>(previous);
            inferred.addAll(store.ids(skuSelections, "attributeId"));
            if (input.get("variants") instanceof List<?> variants) {
                for (Object variant : variants) {
                    if (variant instanceof Map<?,?> row && row.get("attributes") instanceof List<?> selections) {
                        for (Object selection : selections) {
                            if (selection instanceof Map<?,?> value && value.get("attributeId") instanceof String id) {
                                inferred.add(id);
                            }
                        }
                    }
                }
            }
            return List.copyOf(inferred);
        }
        if (!(input.get("attributeTypeIds") instanceof List<?> submitted) || submitted.size() > 30) {
            throw MdmException.bad("最多选择30个辅助属性");
        }
        var ids = new LinkedHashSet<String>();
        for (Object item : submitted) {
            if (!(item instanceof String id) || !catalog.types().containsKey(id) || !ids.add(id)) {
                throw MdmException.bad("请选择有效且不重复的辅助属性");
            }
            if (!bool(catalog.types().get(id), "enabled") && !previous.contains(id)) {
                throw MdmException.bad("辅助属性已停用");
            }
        }
        return List.copyOf(ids);
    }

    static String digest(String value){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static String signature(List<Map<String,Object>> selections){
        return digest(selections.stream().map(row->str(row,"attributeId")+":"+str(row,"valueId")).sorted().collect(Collectors.joining("|")));
    }
    void write(String tenant,String skuId,List<Map<String,Object>> selections,boolean replace){
        if(replace)store.update("DELETE FROM mdm_sku_attribute WHERE tenant_code=:tenant AND sku_id=:sku",map("tenant",tenant,"sku",skuId));
        if(selections.isEmpty())return;
        @SuppressWarnings("unchecked")
        Map<String,Object>[] rows=selections.stream().map(row->map("tenant",tenant,"sku",skuId,"attribute",str(row,"attributeId"),"value",str(row,"valueId"))).toArray(Map[]::new);
        store.db.batchUpdate("INSERT INTO mdm_sku_attribute(tenant_code,sku_id,attribute_id,value_id) VALUES(:tenant,:sku,:attribute,:value)",rows);
    }
}
