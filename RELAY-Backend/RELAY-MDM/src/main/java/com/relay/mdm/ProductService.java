package com.relay.mdm;

import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.util.*;
import static com.relay.mdm.MdmStore.*;

@Service
public class ProductService {
    private final MdmStore store;
    private final SystemGateway system;
    private final ProductAttributes attributes;
    private final ProductImages images;
    ProductService(MdmStore store,SystemGateway system,ProductAttributes attributes,ProductImages images){
        this.store=store;this.system=system;this.attributes=attributes;this.images=images;
    }
    private static final String SELECT="SELECT s.*,p.name,p.model,p.category,p.category_id,p.brand,p.tax_rate,p.image_key,p.attribute_type_ids FROM mdm_sku s JOIN mdm_product p ON p.id=s.product_id AND p.tenant_code=s.tenant_code WHERE s.tenant_code=:tenant AND s.deleted_at IS NULL";
    MasterDataService.Page list(SystemGateway.Actor actor,MasterDataService.Filter filter){
        var params=map("tenant",actor.tenant(),"limit",filter.pageSize(),"offset",filter.offset());
        String sql=SELECT;
        if(!filter.keyword().isBlank()){
            sql+=" AND (s.code LIKE :keyword OR s.barcode LIKE :keyword OR p.name LIKE :keyword OR p.model LIKE :keyword OR p.category LIKE :keyword OR p.brand LIKE :keyword)";
            params.put("keyword","%"+filter.keyword().trim()+"%");
        }
        if(!filter.status().isBlank()){sql+=" AND s.enabled=:enabled";params.put("enabled","ENABLED".equals(filter.status()));}
        if(!filter.categoryId().isBlank()){sql+=" AND p.category_id=:category";params.put("category",filter.categoryId());}
        var rows=store.rows("SELECT x.*,COUNT(*) OVER() AS matched_total FROM ("+sql+
                ") x ORDER BY x.updated_at DESC,x.id LIMIT :limit OFFSET :offset",params);
        long total=rows.isEmpty()?(filter.offset()==0?0:store.count("SELECT COUNT(*) FROM ("+sql+") x",params)):
                ((Number)rows.getFirst().get("matchedTotal")).longValue();
        rows.forEach(row->row.remove("matchedTotal"));
        decorate(actor.tenant(),rows);
        return new MasterDataService.Page(rows,total);
    }
    Map<String,Object> detail(SystemGateway.Actor actor,String id){
        var row=store.one(SELECT+" AND s.id=:id",map("tenant",actor.tenant(),"id",id));
        decorate(actor.tenant(),List.of(row));return row;
    }
    List<Map<String,Object>> options(SystemGateway.Actor actor){
        var rows=store.rows(SELECT+" AND s.enabled=TRUE ORDER BY p.name,s.code",map("tenant",actor.tenant()));
        decorate(actor.tenant(),rows);
        return rows.stream().filter(r->bool(r,"unitEnabled")&&bool(r,"warehouseEnabled")).toList();
    }
    private void decorate(String tenant,List<Map<String,Object>> rows){
        if(rows.isEmpty())return;
        var specs=store.index("mdm_product_spec",tenant,store.ids(rows,"specId"),"id,color,size,material,attribute_signature");
        var assigned=attributes.assigned(tenant,store.ids(rows,"id"));
        Map<String,List<String>> typeIdsByProduct = new HashMap<>();
        for (var row : rows) {
            typeIdsByProduct.computeIfAbsent(str(row,"productId"),
                    ignored -> attributes.readTypeIds(row.get("attributeTypeIds")));
        }
        var typeIds = typeIdsByProduct.values().stream().flatMap(Collection::stream).distinct().toList();
        var typeNames = store.index("mdm_attribute", tenant, typeIds, "id,name");
        var categories=store.index("mdm_product_category",tenant,store.ids(rows,"categoryId"),"id,name");
        var singles=store.index("mdm_single_unit",tenant,store.ids(rows,"singleUnitId"),"id,name,code,enabled");
        var planIds=store.ids(rows,"unitPlanId");
        var plans=store.index("mdm_unit_plan",tenant,planIds,"id,name,base_unit,base_label,enabled");
        var warehouses=store.index("mdm_warehouse",tenant,store.ids(rows,"warehouseId"),"id,name,enabled");
        var suppliers=store.index("mdm_partner",tenant,store.ids(rows,"supplierId"),"id,name");
        var lines=new HashMap<String,List<Map<String,Object>>>();
        if(!planIds.isEmpty())store.rows("SELECT plan_id,unit_code,unit_label,factor FROM mdm_unit_line WHERE tenant_code=:tenant AND plan_id IN (:ids) ORDER BY sort_order",map("tenant",tenant,"ids",planIds))
                .forEach(r->lines.computeIfAbsent(str(r,"planId"),k->new ArrayList<>()).add(r));
        var settings=new HashMap<String,Map<String,Object>>();
        store.rows("SELECT * FROM mdm_sku_warehouse WHERE tenant_code=:tenant AND sku_id IN (:ids)",map("tenant",tenant,"ids",store.ids(rows,"id")))
                .forEach(r->settings.put(str(r,"skuId")+":"+str(r,"warehouseId"),r));
        for(var row:rows){
            var spec=specs.get(str(row,"specId"));for(String k:List.of("color","size","material","attributeSignature"))row.put(k,spec.get(k));
            row.put("attributes",assigned.getOrDefault(str(row,"id"),List.of()));
            var selectedTypes = typeIdsByProduct.get(str(row,"productId"));
            row.put("attributeTypeIds", selectedTypes);
            row.put("attributeTypes", selectedTypes.stream().map(typeNames::get).filter(Objects::nonNull).toList());
            var category=categories.get(str(row,"categoryId"));
            if(category!=null)row.put("category",str(category,"name"));
            row.put("imageUrl",images.url(tenant,str(row,"imageKey")));
            var plan=plans.get(str(row,"unitPlanId"));
            if(plan==null){
                var unit=singles.get(str(row,"singleUnitId"));
                plan=map("id","","name",unit.get("name"),"baseUnit",unit.get("code"),"baseLabel",unit.get("name"),"enabled",unit.get("enabled"));
            }
            row.put("unitPlanName",plan.get("name"));row.put("baseUnit",plan.get("baseUnit"));row.put("baseLabel",plan.get("baseLabel"));row.put("unitEnabled",plan.get("enabled"));
            var units=new ArrayList<Map<String,Object>>();units.add(map("unitCode",plan.get("baseUnit"),"unitLabel",plan.get("baseLabel"),"factor",1));units.addAll(lines.getOrDefault(str(plan,"id"),List.of()));row.put("units",units);
            var wh=warehouses.get(str(row,"warehouseId"));row.put("warehouseName",wh.get("name"));row.put("warehouseEnabled",wh.get("enabled"));
            var supplier=suppliers.get(str(row,"supplierId"));row.put("supplierName",supplier==null?"":supplier.get("name"));
            var setting=settings.get(str(row,"id")+":"+str(row,"warehouseId"));if(setting!=null)for(String k:List.of("safetyStock","maxStock","leadDays","minPurchase","location"))row.put(k,setting.get(k));
        }
    }
    private String reference(SystemGateway.Actor actor,String table,String value,Map<String,Object> old,String field,String extra){
        var row=store.one("SELECT * FROM "+table+" WHERE tenant_code=:tenant AND deleted_at IS NULL AND (id=:value OR code=:value)"+extra,map("tenant",actor.tenant(),"value",value));
        String id=str(row,"id");
        if(!bool(row,"enabled")&&(old==null||!id.equals(str(old,field))))throw MdmException.bad("引用资料已停用");
        return id;
    }
    Map<String,Object> save(SystemGateway.Actor actor,String id,Map<String,Object> input,boolean minimal,String uploadedImage){
        var old=id==null?null:detail(actor,id);
        String productId=old==null?uuid():str(old,"productId");
        String skuId=id==null?uuid():id;
        if(old!=null&&(version(input)!=version(old)||!code(input).equals(str(old,"code"))))throw MdmException.conflict("编码不可修改或资料版本已变化");
        BigDecimal rate=decimal(input,"taxRate",BigDecimal.ZERO,BigDecimal.valueOf(100),2,true);
        if(old==null||rate.compareTo(new BigDecimal(str(old,"taxRate")))!=0)system.activeDictionaryValue(actor,"mdm_tax_rate",rate.stripTrailingZeros().toPlainString());
        String categoryValue=str(input,"categoryId");
        if(categoryValue.isBlank()&&old!=null)categoryValue=str(old,"categoryId");
        if(categoryValue.isBlank())throw MdmException.bad("请选择商品分类");
        var category=store.one("SELECT id,name,enabled FROM mdm_product_category WHERE tenant_code=:tenant AND deleted_at IS NULL AND (id=:value OR code=:value)",map("tenant",actor.tenant(),"value",categoryValue));
        if(!bool(category,"enabled")&&(old==null||!str(old,"categoryId").equals(str(category,"id"))))throw MdmException.bad("商品分类已停用");
        String imageKey=uploadedImage!=null?uploadedImage:bool(input,"removeImage")?null:old==null?null:nullable(str(old,"imageKey"));
        var common=map("name",text(input,"name",160,true),"model",old==null?"":str(old,"model"),"category",str(category,"name"),
                "categoryId",str(category,"id"),"brand",old==null?"":str(old,"brand"),"taxRate",rate,"imageKey",imageKey);
        var attributeCatalog=attributes.catalog(actor.tenant());
        var selections=attributes.resolve(attributeCatalog,input,old);
        @SuppressWarnings("unchecked")
        List<String> previousTypes = old == null ? List.of() : (List<String>) old.get("attributeTypeIds");
        var selectedTypes = attributes.resolveTypes(attributeCatalog,input,previousTypes,selections);
        common.put("attributeTypeIds", attributes.writeTypeIds(selectedTypes));
        String base=str(input,"baseUnit");
        boolean multi=input.containsKey("multiUnit")?bool(input,"multiUnit"):!str(input,"unitPlanId").isBlank();
        String planId="",singleId=null;
        if(input.containsKey("multiUnit")&&base.isBlank())throw MdmException.bad("请选择单计量单位");
        if(multi){
            var plan=store.one("SELECT id,base_unit,enabled FROM mdm_unit_plan WHERE tenant_code=:tenant AND deleted_at IS NULL AND (id=:value OR code=:value)",
                    map("tenant",actor.tenant(),"value",text(input,"unitPlanId",64,true)));
            planId=str(plan,"id");
            if(!bool(plan,"enabled")&&(old==null||!planId.equals(str(old,"unitPlanId"))))throw MdmException.bad("计量方案已停用");
            if(!base.isBlank()&&!base.equals(str(plan,"baseUnit")))throw MdmException.bad("多计量单位方案与单计量单位不匹配");
        }else{
            singleId=reference(actor,"mdm_single_unit",text(input,"baseUnit",64,true),old,"singleUnitId","");
        }
        String warehouseId=reference(actor,"mdm_warehouse",text(input,"warehouseId",64,true),old,"warehouseId","");
        String supplierId=str(input,"supplierId");
        if(!supplierId.isBlank())supplierId=reference(actor,"mdm_partner",supplierId,old,"supplierId"," AND partner_type='SUPPLIER'");
        var factors=new HashSet<BigDecimal>(Set.of(BigDecimal.ONE));
        if(multi)store.rows("SELECT factor FROM mdm_unit_line WHERE tenant_code=:tenant AND plan_id=:id",map("tenant",actor.tenant(),"id",planId)).forEach(r->factors.add(unitFactor(r,"factor").stripTrailingZeros()));
        BigDecimal purchase=multi&&input.containsKey("purchaseFactor")?unitFactor(input,"purchaseFactor").stripTrailingZeros():BigDecimal.ONE;
        BigDecimal sales=multi&&input.containsKey("salesFactor")?unitFactor(input,"salesFactor").stripTrailingZeros():BigDecimal.ONE;
        if(!factors.contains(purchase)||!factors.contains(sales))throw MdmException.bad("购销单位必须属于所选计量方案");
        BigDecimal moneyMax=new BigDecimal("1000000000000"),qtyMax=new BigDecimal("10000000000");
        var sku=map("code",code(input),"barcode",nullable(text(input,"barcode",80,false)),"unitPlanId",planId,"singleUnitId",singleId,"purchaseFactor",purchase,"salesFactor",sales,"price",decimal(input,"price",BigDecimal.ZERO,moneyMax,2,false),"cost",decimal(input,"cost",BigDecimal.ZERO,moneyMax,2,false),"supplierId",nullable(supplierId),"warehouseId",warehouseId,"lotManaged",bool(input,"lotManaged"),"serialManaged",bool(input,"serialManaged"),"shelfLife",integer(input,"shelfLife",0,36500,false),"origin",text(input,"origin",100,false),"enabled",!input.containsKey("enabled")||bool(input,"enabled"),"remark",text(input,"remark",500,false));
        var safety=decimal(input,"safetyStock",BigDecimal.ZERO,qtyMax,4,false);var max=decimal(input,"maxStock",BigDecimal.ZERO,qtyMax,4,false);
        if(max.signum()>0&&max.compareTo(safety)<0)throw MdmException.bad("最高库存不能低于安全库存");
        var setting=map("tenantCode",actor.tenant(),"warehouseId",warehouseId,"safetyStock",safety,"maxStock",max,"leadDays",integer(input,"leadDays",0,3650,false),"minPurchase",decimal(input,"minPurchase",BigDecimal.ZERO,qtyMax,4,false),"location",text(input,"location",120,false));
        if(old==null){var p=map("id",productId,"tenantCode",actor.tenant());p.putAll(common);store.insert("mdm_product",p);}
        else{
            var p=new LinkedHashMap<>(common);p.put("tenant",actor.tenant());p.put("id",productId);
            store.update("UPDATE mdm_product SET name=:name,model=:model,category=:category,category_id=:categoryId,brand=:brand,tax_rate=:taxRate,image_key=:imageKey,attribute_type_ids=:attributeTypeIds WHERE tenant_code=:tenant AND id=:id",p);
            store.update("UPDATE mdm_sku SET version=version+1 WHERE tenant_code=:tenant AND product_id=:id AND id<>:sku",map("tenant",actor.tenant(),"id",productId,"sku",skuId));
        }
        var saved=saveSku(actor,productId,skuId,old,sku,setting,common,selections,minimal);
        if(input.get("variants") instanceof List<?> variants){
            if(variants.size()>100)throw MdmException.bad("一次最多新增100个规格");
            for(Object value:variants){
                if(!(value instanceof Map<?,?> raw))throw MdmException.bad("扩展规格格式不正确");
                var variant=new LinkedHashMap<String,Object>();raw.forEach((k,v)->variant.put(String.valueOf(k),v));
                var next=new LinkedHashMap<>(sku);next.put("barcode",nullable(text(variant,"barcode",80,false)));
                String prefix=str(sku,"code");String nextCode=str(variant,"code");
                if(nextCode.isBlank()){
                    for(int n=2;n<10000;n++){
                        String candidate=prefix.substring(0,Math.min(58,prefix.length()))+"-"+n;
                        if(store.count("SELECT COUNT(*) FROM mdm_sku WHERE tenant_code=:tenant AND code=:code",map("tenant",actor.tenant(),"code",candidate))==0){nextCode=candidate;break;}
                    }
                }
                variant.put("code",nextCode);next.put("code",code(variant));
                var variantAttributes=attributes.resolve(attributeCatalog,variant,null);
                saveSku(actor,productId,uuid(),null,next,setting,common,variantAttributes,true);
            }
        }
        return saved;
    }
    private BigDecimal unitFactor(Map<String,Object> row,String field){
        return decimal(row,field,new BigDecimal("0.000001"),new BigDecimal("1000000"),12,true);
    }
    private Map<String,Object> saveSku(SystemGateway.Actor actor,String productId,String id,Map<String,Object> old,Map<String,Object> sku,
            Map<String,Object> setting,Map<String,Object> common,List<Map<String,Object>> selections,boolean minimal){
        String specId=old==null?uuid():str(old,"specId");
        String signature=ProductAttributes.signature(selections);
        var spec=map("id",specId,"tenantCode",actor.tenant(),"productId",productId,"attributeSignature",signature);
        boolean attributesChanged=old==null||!signature.equals(str(old,"attributeSignature"));
        if(old==null){
            store.insert("mdm_product_spec",spec);
            var data=map("id",id,"tenantCode",actor.tenant(),"productId",productId,"specId",specId);data.putAll(sku);store.insert("mdm_sku",data);
        }else{
            if(attributesChanged)store.update("UPDATE mdm_product_spec SET attribute_signature=:attributeSignature WHERE tenant_code=:tenantCode AND id=:id",spec);
            store.change("mdm_sku",actor.tenant(),id,version(old),sku);
            store.update("DELETE FROM mdm_sku_warehouse WHERE tenant_code=:tenant AND sku_id=:id",map("tenant",actor.tenant(),"id",id));
        }
        if(attributesChanged)attributes.write(actor.tenant(),id,selections,old!=null);
        var config=new LinkedHashMap<>(setting);config.put("skuId",id);store.insert("mdm_sku_warehouse",config);
        Map<String,Object> saved;
        if(minimal){
            saved=map("id",id,"tenantCode",actor.tenant(),"productId",productId,"specId",specId,"version",old==null?1:version(old)+1);
            saved.putAll(common);saved.putAll(sku);saved.putAll(setting);saved.put("attributes",selections);
            saved.put("attributeTypeIds", attributes.readTypeIds(common.get("attributeTypeIds")));
        }else saved=detail(actor,id);
        store.audit(actor,"master",id,old==null?"CREATE":"UPDATE",old,saved);
        return minimal?null:saved;
    }
}
