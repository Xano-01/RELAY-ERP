package com.relay.system.catalog;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
public interface CatalogMapper {
    @Select("SELECT resource_key, parent_key, realm, resource_type, title, route_key, permission_code, icon, sort_order, enabled, version FROM sys_resource ORDER BY sort_order, resource_key")
    List<Resource> resources();

    @Select("SELECT id, code, name, remark, enabled, version FROM sys_dict_type WHERE deleted_at IS NULL ORDER BY code")
    List<DictionaryType> types();

    @Select("""
            SELECT i.id,i.type_id,i.value,i.label,i.sort_order,
                   (i.enabled AND t.enabled) AS enabled,i.version
            FROM sys_dict_item i JOIN sys_dict_type t ON t.id=i.type_id
            WHERE t.code=#{code} AND t.deleted_at IS NULL AND i.deleted_at IS NULL
            ORDER BY i.sort_order,i.value
            """)
    List<DictionaryItem> entries(@Param("code") String code);

    @Select("SELECT i.id,i.type_id,i.value,i.label,i.sort_order,i.enabled,i.version FROM sys_dict_item i JOIN sys_dict_type t ON t.id=i.type_id WHERE i.type_id=#{typeId} AND i.deleted_at IS NULL AND t.deleted_at IS NULL ORDER BY i.sort_order,i.value")
    List<DictionaryItem> items(@Param("typeId") String typeId);
}
