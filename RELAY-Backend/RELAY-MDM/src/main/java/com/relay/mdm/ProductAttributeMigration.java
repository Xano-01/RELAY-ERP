package com.relay.mdm;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.stream.Collectors;
import static com.relay.mdm.MdmStore.*;

@Component
class ProductAttributeMigration implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final MdmStore store;
    private final ProductAttributes attributes;

    ProductAttributeMigration(JdbcTemplate jdbc,TransactionTemplate transaction,MdmStore store,ProductAttributes attributes){
        this.jdbc=jdbc;this.transaction=transaction;this.store=store;this.attributes=attributes;
    }

    @Override public void run(ApplicationArguments args){
        transaction.executeWithoutResult(status->{
            migrate();
            if (!jdbc.queryForList("SELECT id FROM mdm_product WHERE attribute_type_ids IS NULL LIMIT 1").isEmpty()) {
                jdbc.update("""
                        UPDATE mdm_product p LEFT JOIN (
                            SELECT tenant_code,product_id,JSON_ARRAYAGG(attribute_id) AS type_ids
                            FROM (
                                SELECT DISTINCT s.tenant_code,s.product_id,a.attribute_id
                                FROM mdm_sku s JOIN mdm_sku_attribute a ON a.tenant_code=s.tenant_code AND a.sku_id=s.id
                                WHERE s.deleted_at IS NULL
                            ) assigned
                            GROUP BY tenant_code,product_id
                        ) types ON types.tenant_code=p.tenant_code AND types.product_id=p.id
                        SET p.attribute_type_ids=COALESCE(types.type_ids,JSON_ARRAY())
                        WHERE p.attribute_type_ids IS NULL
                        """);
            }
        });
        if(jdbc.queryForList("SHOW INDEX FROM mdm_product_spec WHERE Key_name='uq_attribute_spec'").isEmpty())
            jdbc.execute("ALTER TABLE mdm_product_spec ADD UNIQUE KEY uq_attribute_spec (tenant_code,product_id,attribute_signature)");
        if(!jdbc.queryForList("SHOW INDEX FROM mdm_product_spec WHERE Key_name='uq_spec'").isEmpty())
            jdbc.execute("ALTER TABLE mdm_product_spec DROP INDEX uq_spec");
    }

    private void migrate(){
        var pending=store.rows("""
                SELECT s.id,s.tenant_code,s.product_id,s.spec_id,p.color,p.size,p.material
                FROM mdm_sku s JOIN mdm_product_spec p ON p.tenant_code=s.tenant_code AND p.id=s.spec_id
                WHERE p.attribute_signature IS NULL
                """,Map.of());
        var tenants=pending.stream().collect(Collectors.groupingBy(row->str(row,"tenantCode")));
        for(var entry:tenants.entrySet()){
            String tenant=entry.getKey();
            var products=store.index("mdm_product",tenant,store.ids(entry.getValue(),"productId"),"id,model,brand");
            var catalog=attributes.catalog(tenant);
            for(var row:entry.getValue()){
                var product=products.get(str(row,"productId"));
                List<Map<String,Object>> selections=new ArrayList<>();
                if(product!=null){
                    add(tenant,catalog,selections,"型号规格",str(product,"model"));
                    add(tenant,catalog,selections,"品牌",str(product,"brand"));
                }
                add(tenant,catalog,selections,"颜色",str(row,"color"));
                add(tenant,catalog,selections,"尺寸",str(row,"size"));
                add(tenant,catalog,selections,"材质",str(row,"material"));
                attributes.write(tenant,str(row,"id"),selections,true);
                store.update("UPDATE mdm_product_spec SET attribute_signature=:signature WHERE tenant_code=:tenant AND id=:id",
                        map("signature",ProductAttributes.signature(selections),"tenant",tenant,"id",str(row,"specId")));
            }
        }
        store.update("UPDATE mdm_product_spec SET attribute_signature=SHA2(CONCAT('legacy:',id),256) WHERE attribute_signature IS NULL",Map.of());
    }

    private void add(String tenant,ProductAttributes.Catalog catalog,List<Map<String,Object>> selections,String name,String valueName){
        if(valueName.isBlank())return;
        var type=catalog.types().values().stream().filter(row->name.equalsIgnoreCase(str(row,"name"))).findFirst().orElse(null);
        if(type==null){
            type=map("id",uuid(),"tenantCode",tenant,"code","ATTR-"+ProductAttributes.digest(name).substring(0,20),"name",name);
            store.insert("mdm_attribute",type);
            catalog.types().put(str(type,"id"),type);
        }
        String attributeId=str(type,"id");
        var value=catalog.values().values().stream().filter(row->attributeId.equals(str(row,"attributeId"))&&valueName.equalsIgnoreCase(str(row,"name"))).findFirst().orElse(null);
        if(value==null){
            value=map("id",uuid(),"tenantCode",tenant,"attributeId",attributeId,"code","VAL-"+ProductAttributes.digest(valueName).substring(0,20),"name",valueName);
            store.insert("mdm_attribute_value",value);
            catalog.values().put(str(value,"id"),value);
        }
        selections.add(map("attributeId",attributeId,"valueId",str(value,"id")));
    }
}
