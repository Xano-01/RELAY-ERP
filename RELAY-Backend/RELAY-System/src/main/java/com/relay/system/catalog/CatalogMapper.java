package com.relay.system.catalog;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
public interface CatalogMapper {
    @Select("SELECT resource_key, parent_key, realm, resource_type, title, route_key, permission_code, icon, sort_order, enabled, version FROM sys_resource ORDER BY sort_order, resource_key")
    List<Resource> resources();

    @Select("SELECT id, code, name, remark, enabled, version FROM sys_dict_type ORDER BY code")
    List<DictionaryType> types();

    @Select("SELECT id, type_id, value, label, sort_order, enabled, version FROM sys_dict_item WHERE type_id = #{typeId} ORDER BY sort_order, value")
    List<DictionaryItem> items(@Param("typeId") String typeId);
}
