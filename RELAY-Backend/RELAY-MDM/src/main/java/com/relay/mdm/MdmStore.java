package com.relay.mdm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class MdmStore {
    final NamedParameterJdbcTemplate db;
    final ObjectMapper json;
    public MdmStore(NamedParameterJdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}

    static Map<String,Object> map(Object... values){
        Map<String,Object> result=new LinkedHashMap<>();
        for(int i=0;i<values.length;i+=2)result.put((String)values[i],values[i+1]);
        return result;
    }
    static String snake(String value){return value.replaceAll("([A-Z])","_$1").toLowerCase(Locale.ROOT);}
    static String camel(String value){
        StringBuilder b=new StringBuilder(); boolean upper=false;
        for(char ch:value.toLowerCase(Locale.ROOT).toCharArray()){
            if(ch=='_'){upper=true;continue;}
            b.append(upper?Character.toUpperCase(ch):ch);upper=false;
        }
        return b.toString();
    }
    List<Map<String,Object>> rows(String sql,Map<String,Object> params){
        return db.queryForList(sql,params).stream().map(row->{
            Map<String,Object> result=new LinkedHashMap<>();
            row.forEach((key,value)->result.put(camel(key),value));
            return result;
        }).toList();
    }
    Map<String,Object> one(String sql,Map<String,Object> params){
        return rows(sql,params).stream().findFirst().orElseThrow(MdmException::missing);
    }
    long count(String sql,Map<String,Object> params){return Objects.requireNonNull(db.queryForObject(sql,params,Long.class));}
    int update(String sql,Map<String,Object> params){return db.update(sql,params);}
    void insert(String table,Map<String,Object> fields){
        String columns=String.join(",",fields.keySet().stream().map(MdmStore::snake).toList());
        String values=fields.keySet().stream().map(k->":"+k).collect(Collectors.joining(","));
        db.update("INSERT INTO "+table+"("+columns+") VALUES("+values+")",fields);
    }
    void lock(String tenant){
        // A real write holds the tenant's serialization lock through the transaction.
        update("""
                INSERT INTO mdm_tenant_lock(tenant_code,mutation_seq) VALUES(:tenant,1)
                ON DUPLICATE KEY UPDATE mutation_seq=mutation_seq+1
                """,map("tenant",tenant));
    }
    Map<String,Object> find(MdmDefinitions def,String tenant,String id){
        var params=def.parameters(tenant);params.put("id",id);
        return one("SELECT * FROM "+def.table+" WHERE "+def.condition()+" AND id=:id",params);
    }
    Map<String,Object> label(String table,String tenant,String id){
        return one("SELECT id,code,name,enabled FROM "+table+" WHERE tenant_code=:tenant AND id=:id",map("tenant",tenant,"id",id));
    }
    Map<String,Map<String,Object>> index(String table,String tenant,Collection<String> ids,String columns){
        if(ids.isEmpty())return Map.of();
        return rows("SELECT "+columns+" FROM "+table+" WHERE tenant_code=:tenant AND id IN (:ids)",map("tenant",tenant,"ids",ids))
                .stream().collect(Collectors.toMap(row->str(row,"id"),row->row));
    }
    List<String> ids(List<Map<String,Object>> rows,String key){
        return rows.stream().map(r->str(r,key)).filter(v->!v.isBlank()).distinct().toList();
    }
    void change(String table,String tenant,String id,long version,Map<String,Object> fields){
        Map<String,Object> params=new LinkedHashMap<>(fields);
        params.put("tenant",tenant);params.put("recordId",id);params.put("expectedVersion",version);
        String assignments=fields.keySet().stream().map(k->snake(k)+"=:"+k).collect(Collectors.joining(","));
        if(update("UPDATE "+table+" SET "+assignments+",version=version+1 WHERE tenant_code=:tenant AND id=:recordId AND version=:expectedVersion",params)!=1)
            throw MdmException.conflict("资料已被其他操作修改，请刷新后重试");
    }
    void audit(SystemGateway.Actor actor,String key,String id,String action,Map<String,Object> before,Map<String,Object> after){
        try{
            insert("mdm_audit_log",map("id",uuid(),"tenantCode",actor.tenant(),"userId",actor.id(),"resourceKey",key,"recordId",id,
                    "action",action,"beforeValue",before==null?null:json.writeValueAsString(mask(before)),
                    "afterValue",after==null?null:json.writeValueAsString(mask(after))));
        }catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException(e);}
    }
    static Map<String,Object> mask(Map<String,Object> value){
        var copy=new LinkedHashMap<>(value);
        copy.remove("imageUrl");
        for(String field:List.of("accountNo","bankNo")) if(copy.containsKey(field))copy.put(field,masked(str(copy,field)));
        return copy;
    }
    static String masked(String v){return v.isBlank()?"":v.length()<=4?"****":"****"+v.substring(v.length()-4);}
    static String uuid(){return UUID.randomUUID().toString();}
    static String str(Map<String,Object> row,String key){return Objects.toString(row.get(key),"").trim();}
    static String text(Map<String,Object> data,String key,int max,boolean required){
        String v=str(data,key);
        if((required&&v.isBlank())||v.length()>max)throw MdmException.bad(key+" 不能为空或超过 "+max+" 字符");
        return v;
    }
    static String code(Map<String,Object> row){
        String val=text(row,"code",64,true).toUpperCase(Locale.ROOT);
        if(!val.matches("[A-Z0-9][A-Z0-9_.-]{0,63}"))throw MdmException.bad("编码仅支持字母、数字、点、下划线和横线");
        return val;
    }
    static BigDecimal decimal(Map<String,Object> row,String key,BigDecimal min,BigDecimal max,int scale,boolean required){
        try{
            String text=str(row,key); if(text.isBlank()&&!required)return BigDecimal.ZERO.setScale(scale);
            BigDecimal v=new BigDecimal(text).setScale(scale,java.math.RoundingMode.UNNECESSARY);
            if(v.compareTo(min)<0||v.compareTo(max)>0)throw new ArithmeticException();
            return v;
        }catch(IllegalArgumentException|ArithmeticException e){throw MdmException.bad(key+" 数值范围或精度不正确");}
    }
    static int integer(Map<String,Object> row,String key,int min,int max,boolean required){
        return decimal(row,key,BigDecimal.valueOf(min),BigDecimal.valueOf(max),0,required).intValueExact();
    }
    static boolean bool(Map<String,Object> row,String key){
        Object value=row.get(key);return value instanceof Boolean b?b:value instanceof Number n?n.intValue()!=0:"true".equalsIgnoreCase(String.valueOf(value))||"1".equals(String.valueOf(value));
    }
    static long version(Map<String,Object> row){
        try{return Long.parseLong(str(row,"version"));}catch(NumberFormatException e){throw MdmException.bad("缺少资料版本，请重新加载");}
    }
    static LocalDate date(Map<String,Object> row,String key){
        try{return LocalDate.parse(str(row,key));}catch(java.time.format.DateTimeParseException e){throw MdmException.bad("日期格式不正确");}
    }
    static String nullable(String s){return s.isBlank()?null:s;}
}
