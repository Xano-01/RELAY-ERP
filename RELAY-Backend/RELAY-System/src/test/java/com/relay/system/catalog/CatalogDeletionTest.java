package com.relay.system.catalog;

import com.relay.system.auth.Principal;
import com.relay.system.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogDeletionTest {
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final CatalogMapper mapper=mock(CatalogMapper.class);
    private final CatalogService service=new CatalogService(jdbc,mapper,null,null);
    private final Principal actor=new Principal("admin","Admin","admin","platform","","RELAY","session");
    private Resource resource(String key,String parent,String type,String route,String permission){
        return new Resource(key,parent,"platform",type,key,route,permission,"folder",1,true,1);
    }
    private void resources(){
        when(mapper.resources()).thenReturn(List.of(
                resource("sys","","DIRECTORY",null,null),resource("page-menus","sys","PAGE","menus","menus:read"),
                resource("button-menus-edit","page-menus","BUTTON",null,"menus:edit"),
                resource("custom","","DIRECTORY",null,null),resource("child","custom","PAGE","child","child:read")));
    }
    @Test void protectsRequiredResourcesAndRejectsStaleSubtree(){
        resources();
        assertThrows(ApiException.class,()->service.deleteResource(actor,"sys",1));
        assertThrows(ApiException.class,()->service.deleteResource(actor,"custom",1));
    }
    @Test void deletesAConfirmedLeafAndBumpsPermissionVersion(){
        resources();
        when(jdbc.update("DELETE FROM sys_resource WHERE resource_key=? AND version=?","child",1L)).thenReturn(1);
        service.deleteResource(actor,"child",1);
        verify(jdbc).update("DELETE FROM sys_resource WHERE resource_key=? AND version=?","child",1L);
        verify(jdbc).update("DELETE FROM sys_role_grant WHERE resource_key=?","child");
        verify(jdbc).update("INSERT INTO sys_meta(meta_key,meta_value) VALUES('permission_version',1) ON DUPLICATE KEY UPDATE meta_value=meta_value+1");
    }
}