package com.relay.system.catalog;

import com.relay.system.auth.Principal;
import com.relay.system.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class DictionaryService {
    private final CatalogMapper mapper;
    private final CatalogService catalog;
    private final JdbcTemplate jdbc;
    public DictionaryService(CatalogMapper mapper,CatalogService catalog,JdbcTemplate jdbc) {this.mapper=mapper;this.catalog=catalog;this.jdbc=jdbc;}
    public record TypeInput(String id,String code,String name,String remark,boolean enabled,long version) {}
    public record ItemInput(String id,String typeId,String value,String label,int sortOrder,boolean enabled,long version) {}
    public List<DictionaryType> types(Principal principal) {catalog.platform(principal,"dictionary:read");return mapper.types();}
    public List<DictionaryItem> items(Principal principal,String typeId) {catalog.platform(principal,"dictionary:read");return mapper.items(typeId);}
    public List<DictionaryItem> options(String code) {
        return entries(code).stream().filter(DictionaryItem::enabled).toList();
    }
    public List<DictionaryItem> entries(String code) {
        return mapper.entries(code);
    }
    @Transactional
    public DictionaryType saveType(Principal principal,TypeInput input) {
        catalog.platform(principal,"dictionary:edit");
        CatalogService.requireText(input.code(),80,"字典编码");CatalogService.requireText(input.name(),100,"字典名称");
        if(!input.code().matches("[A-Za-z][A-Za-z0-9_.-]{0,79}")) throw ApiException.bad("字典编码格式不正确");
        String remark=Objects.toString(input.remark(),"");if(remark.length()>500)throw ApiException.bad("备注长度不能超过500");
        String id=input.id();
        if(id==null||id.isBlank()) {id=UUID.randomUUID().toString();jdbc.update("INSERT INTO sys_dict_type(id,code,name,remark,enabled) VALUES(?,?,?,?,?)",id,input.code(),input.name(),remark,input.enabled());}
        else {if(jdbc.update("UPDATE sys_dict_type SET name=?,remark=?,enabled=?,version=version+1 WHERE id=? AND code=? AND version=? AND deleted_at IS NULL",input.name(),remark,input.enabled(),id,input.code(),input.version())!=1)throw ApiException.conflict("字典类型已变更，请刷新");}
        catalog.audit(principal,"DICT_TYPE_SAVE",id);String savedId=id;
        return mapper.types().stream().filter(t->t.id().equals(savedId)).findFirst().orElseThrow();
    }
    @Transactional
    public DictionaryItem saveItem(Principal principal,ItemInput input) {
        catalog.platform(principal,"dictionary:edit");
        CatalogService.requireText(input.value(),100,"字典值");CatalogService.requireText(input.label(),120,"字典标签");
        lockType(input.typeId());
        String id=input.id();
        if(id==null||id.isBlank()){id=UUID.randomUUID().toString();jdbc.update("INSERT INTO sys_dict_item(id,type_id,value,label,sort_order,enabled) VALUES(?,?,?,?,?,?)",id,input.typeId(),input.value(),input.label(),input.sortOrder(),input.enabled());}
        else {if(jdbc.update("UPDATE sys_dict_item SET label=?,sort_order=?,enabled=?,version=version+1 WHERE id=? AND type_id=? AND value=? AND version=? AND deleted_at IS NULL",input.label(),input.sortOrder(),input.enabled(),id,input.typeId(),input.value(),input.version())!=1)throw ApiException.conflict("字典项已变更，请刷新");}
        catalog.audit(principal,"DICT_ITEM_SAVE",id);String savedId=id;
        return mapper.items(input.typeId()).stream().filter(item->item.id().equals(savedId)).findFirst().orElseThrow();
    }

    private String lockType(String id) {
        return jdbc.queryForList("SELECT code FROM sys_dict_type WHERE id=? AND deleted_at IS NULL FOR UPDATE",
                String.class,id).stream().findFirst().orElseThrow(()->ApiException.bad("字典类型不存在"));
    }

    @Transactional
    public void deleteType(Principal principal,String id,long version) {
        catalog.platform(principal,"dictionary:edit");
        String code=lockType(id);
        if(!DictionaryType.deletable(code))throw ApiException.bad("该字典类型仍有业务依赖");
        if(jdbc.update("""
                UPDATE sys_dict_type SET deleted_at=CURRENT_TIMESTAMP,enabled=FALSE,version=version+1
                WHERE id=? AND version=? AND deleted_at IS NULL
                """,id,version)!=1)throw ApiException.conflict("字典类型已变更，请刷新");
        jdbc.update("""
                UPDATE sys_dict_item SET deleted_at=CURRENT_TIMESTAMP,enabled=FALSE,version=version+1
                WHERE type_id=? AND deleted_at IS NULL
                """,id);
        catalog.audit(principal,"DICT_TYPE_DELETE",id);
    }

    @Transactional
    public void deleteItem(Principal principal,String id,long version) {
        catalog.platform(principal,"dictionary:edit");
        String typeId=jdbc.queryForList("SELECT type_id FROM sys_dict_item WHERE id=? AND deleted_at IS NULL",
                String.class,id).stream().findFirst().orElseThrow(()->ApiException.bad("字典项不存在"));
        if(!DictionaryType.deletable(lockType(typeId)))throw ApiException.bad("该字典类型仍有业务依赖");
        if(jdbc.update("""
                UPDATE sys_dict_item SET deleted_at=CURRENT_TIMESTAMP,enabled=FALSE,version=version+1
                WHERE id=? AND type_id=? AND version=? AND deleted_at IS NULL
                """,id,typeId,version)!=1)throw ApiException.conflict("字典项已变更，请刷新");
        catalog.audit(principal,"DICT_ITEM_DELETE",id);
    }
}
