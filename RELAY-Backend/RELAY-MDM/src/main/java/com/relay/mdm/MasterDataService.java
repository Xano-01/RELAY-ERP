package com.relay.mdm;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import static com.relay.mdm.MdmStore.*;

@Service
public class MasterDataService {
    record Page(List<Map<String,Object>> list,long total) {}
    record Filter(String keyword,String status,String categoryId,String parentId,int pageNum,int pageSize) {
        int offset(){return (Math.max(1,pageNum)-1)*pageSize;}
    }
    private final MdmStore store;
    private final SystemGateway system;
    private final ProductService products;
    private final NumberingService numbering;
    public MasterDataService(MdmStore store,SystemGateway system,ProductService products,NumberingService numbering){
        this.store=store;this.system=system;this.products=products;this.numbering=numbering;
    }

    @Transactional
    public Page list(SystemGateway.Actor actor,MdmDefinitions def,Filter filter,boolean export){
        actor.require(def.permission+(export?":export":":read"));
        if(def==MdmDefinitions.PRODUCTS)return products.list(actor,filter);
        if(def==MdmDefinitions.NUMBERING)return numbering.list(actor,filter);
        prepareWarehouseCategories(actor,def);
        Map<String,Object> params=def.parameters(actor.tenant());
        StringBuilder where=new StringBuilder(def.condition());
        if(!filter.keyword().isBlank()){
            List<String> search=new ArrayList<>(List.of("code","name"));search.addAll(def.search.stream().map(MdmStore::snake).toList());
            where.append(" AND (").append(String.join(" OR ",search.stream().map(key->key+" LIKE :keyword").toList())).append(")");
            params.put("keyword","%"+filter.keyword().trim()+"%");
        }
        if(!filter.status().isBlank()){
            boolean enabled="ENABLED".equals(filter.status());
            if(!enabled&&!"DISABLED".equals(filter.status()))throw MdmException.bad("状态不正确");
            where.append(" AND enabled=:enabled");
            params.put("enabled",enabled);
        }
        if(isPartner(def)){
            if(!filter.categoryId().isBlank()){where.append(" AND category_id=:category");params.put("category",filter.categoryId());}
        }
        if(def==MdmDefinitions.ATTRIBUTE_VALUES&&!filter.categoryId().isBlank()){
            where.append(" AND attribute_id=:attribute");params.put("attribute",filter.categoryId());
        }
        if(isCategory(def)&&filter.parentId()!=null){
            if(filter.parentId().isBlank())where.append(" AND parent_id IS NULL");
            else{where.append(" AND parent_id=:parent");params.put("parent",filter.parentId());}
        }
        params.put("limit",filter.pageSize());params.put("offset",filter.offset());
        List<Map<String,Object>> rows=store.rows("SELECT *,COUNT(*) OVER() AS matched_total FROM "+def.table+
                " WHERE "+where+" ORDER BY updated_at DESC,id LIMIT :limit OFFSET :offset",params);
        long total=rows.isEmpty()?(filter.offset()==0?0:store.count("SELECT COUNT(*) FROM "+def.table+" WHERE "+where,params)):
                ((Number)rows.getFirst().get("matchedTotal")).longValue();
        rows.forEach(row->row.remove("matchedTotal"));
        decorate(actor,def,rows,false);
        return new Page(rows,total);
    }

    @Transactional
    public Map<String,Object> detail(SystemGateway.Actor actor,MdmDefinitions def,String id){
        actor.require(def.permission+":read");
        if(def==MdmDefinitions.PRODUCTS)return products.detail(actor,id);
        if(def==MdmDefinitions.NUMBERING)return numbering.detail(actor,id);
        prepareWarehouseCategories(actor,def);
        var row=store.find(def,actor.tenant(),id);
        decorate(actor,def,List.of(row),actor.can(def.permission+":edit"));
        return row;
    }

    @Transactional
    public Map<String,Object> save(SystemGateway.Actor actor,MdmDefinitions def,String id,Map<String,Object> input,boolean minimal){
        return save(actor,def,id,input,minimal,null);
    }

    @Transactional
    public Map<String,Object> saveProductImage(SystemGateway.Actor actor,String id,Map<String,Object> input,String imageKey){
        return save(actor,MdmDefinitions.PRODUCTS,id,input,true,imageKey);
    }

    private Map<String,Object> save(SystemGateway.Actor actor,MdmDefinitions def,String id,Map<String,Object> input,boolean minimal,String imageKey){
        actor.require(def.permission+(id==null?":create":":edit"));
        store.lock(actor.tenant());
        if(def==MdmDefinitions.PRODUCTS)return products.save(actor,id,input,minimal,imageKey);
        if(def==MdmDefinitions.NUMBERING){
            if(id==null)throw MdmException.bad("请编辑系统登记的单据编码规则");
            return numbering.save(actor,id,input);
        }
        prepareWarehouseCategories(actor,def);
        var old=id==null?null:store.find(def,actor.tenant(),id);
        String key=id==null?uuid():id;
        Map<String,Object> values=fields(actor,def,input,old);
        if(def==MdmDefinitions.UNITS)validateUnits(actor,key,values,input,old);
        if((def==MdmDefinitions.SUPPLIER_TYPES||def==MdmDefinitions.CLIENT_TYPES)&&!bool(values,"enabled")){
            var params=def.parameters(actor.tenant());
            params.put("id",key);
            if(store.count("SELECT COUNT(*) FROM "+def.table+" WHERE "+def.condition()+" AND enabled=TRUE AND id<>:id",params)==0)
                throw MdmException.bad("至少保留一个启用分类");
        }
        if(def==MdmDefinitions.ACCOUNTS)validateAccount(actor,key,values,old);
        if(def==MdmDefinitions.DEPARTMENTS)validateDepartment(actor,key,values,old);
        if(isCategory(def))validateCategoryParent(actor,def,key,values,old);
        if(def==MdmDefinitions.ATTRIBUTE_VALUES&&old!=null&&!str(old,"attributeId").equals(str(values,"attributeId")))
            throw MdmException.bad("已有属性值不可更改所属属性");
        if(old==null){
            var create=map("id",key,"tenantCode",actor.tenant());create.putAll(values);
            if(def.typeColumn!=null)create.put(camel(def.typeColumn),def.typeValue);
            // Older databases retain these historical NOT NULL columns.
            if(isPartner(def)){create.put("grade","");create.put("relationship","");}
            store.insert(def.table,create);
        }else{
            if(!Objects.equals(str(old,"code"),str(values,"code")))throw MdmException.bad("档案编码创建后不可修改");
            store.change(def.table,actor.tenant(),id,version(input),values);
        }
        if(def==MdmDefinitions.UNITS)writeUnitLines(actor,key,input);
        if(minimal){
            var saved=old==null?map("id",key,"tenantCode",actor.tenant()):new LinkedHashMap<>(old);
            saved.putAll(values);
            saved.put("version",old==null?1:version(old)+1);
            if(def.typeColumn!=null)saved.put(camel(def.typeColumn),def.typeValue);
            if(def==MdmDefinitions.UNITS)saved.put("units",input.get("units"));
            saved.remove("updatedAt");
            store.audit(actor,def.permission,key,old==null?"CREATE":"UPDATE",old,saved);
            return null;
        }
        var saved=store.find(def,actor.tenant(),key);
        decorate(actor,def,List.of(saved),actor.can(def.permission+":edit"));
        store.audit(actor,def.permission,key,old==null?"CREATE":"UPDATE",old,saved);
        return saved;
    }

    @Transactional
    public void delete(SystemGateway.Actor actor,MdmDefinitions def,String id,long version){
        if(def==MdmDefinitions.NUMBERING)throw MdmException.bad("单据编码规则由系统维护");
        actor.require(def.permission+":delete");
        store.lock(actor.tenant());

        var record=store.find(def,actor.tenant(),id);
        if(def==MdmDefinitions.ACCOUNTS&&bool(record,"defaultFlag"))
            throw MdmException.conflict("请先将其他启用账户设为默认账户");
        if(hasReference(actor.tenant(),def,id,record))
            throw MdmException.conflict("该资料正在被引用，请先调整关联资料");

        var params=def.parameters(actor.tenant());
        params.put("id",id);
        params.put("version",version);
        if(store.update("UPDATE "+def.table+" SET deleted_at=CURRENT_TIMESTAMP(3),enabled=FALSE,version=version+1"
                +" WHERE "+def.condition()+" AND id=:id AND version=:version",params)!=1)
            throw MdmException.conflict("资料已被其他操作修改，请刷新后重试");
        store.audit(actor,def.permission,id,"DELETE",record,null);
    }

    private boolean hasReference(String tenant,MdmDefinitions def,String id,Map<String,Object> record){
        String query=switch(def){
            case STORES->"SELECT 1 FROM mdm_sku WHERE tenant_code=:tenant AND deleted_at IS NULL AND warehouse_id=:id";
            case PRODUCT_TYPES->"""
                    SELECT 1 FROM mdm_product p JOIN mdm_sku s ON s.tenant_code=p.tenant_code AND s.product_id=p.id
                    WHERE p.tenant_code=:tenant AND p.category_id=:id AND s.deleted_at IS NULL
                    UNION ALL
                    SELECT 1 FROM mdm_product_category WHERE tenant_code=:tenant AND deleted_at IS NULL AND parent_id=:id
                    """;
            case ATTRIBUTES->"""
                    SELECT 1 FROM mdm_attribute_value WHERE tenant_code=:tenant AND deleted_at IS NULL AND attribute_id=:id
                    UNION ALL
                    SELECT 1 FROM mdm_product p JOIN mdm_sku s ON s.tenant_code=p.tenant_code AND s.product_id=p.id
                    WHERE p.tenant_code=:tenant AND s.deleted_at IS NULL AND JSON_CONTAINS(p.attribute_type_ids,JSON_QUOTE(:id))
                    """;
            case ATTRIBUTE_VALUES->"""
                    SELECT 1 FROM mdm_sku_attribute a JOIN mdm_sku s ON s.tenant_code=a.tenant_code AND s.id=a.sku_id
                    WHERE a.tenant_code=:tenant AND a.value_id=:id AND s.deleted_at IS NULL
                    """;
            case WAREHOUSE_TYPES->"""
                    SELECT 1 FROM mdm_warehouse WHERE tenant_code=:tenant AND deleted_at IS NULL AND kind=:code
                    UNION ALL
                    SELECT 1 FROM mdm_warehouse_category WHERE tenant_code=:tenant AND deleted_at IS NULL AND parent_id=:id
                    """;
            case SUPPLIER_TYPES,CLIENT_TYPES->"""
                    SELECT 1 FROM mdm_partner WHERE tenant_code=:tenant AND deleted_at IS NULL AND category_id=:id
                    UNION ALL
                    SELECT 1 FROM mdm_partner_category WHERE tenant_code=:tenant AND deleted_at IS NULL AND parent_id=:id
                    """;
            case SUPPLIERS->"SELECT 1 FROM mdm_sku WHERE tenant_code=:tenant AND deleted_at IS NULL AND supplier_id=:id";
            case METHODS->"SELECT 1 FROM mdm_partner WHERE tenant_code=:tenant AND deleted_at IS NULL AND method_id=:id";
            case DEPARTMENTS->"""
                    SELECT 1 FROM mdm_employee WHERE tenant_code=:tenant AND deleted_at IS NULL AND department_id=:id
                    UNION ALL
                    SELECT 1 FROM mdm_department WHERE tenant_code=:tenant AND deleted_at IS NULL AND parent_id=:id
                    """;
            case UNITS->"SELECT 1 FROM mdm_sku WHERE tenant_code=:tenant AND deleted_at IS NULL AND unit_plan_id=:id";
            case SINGLE_UNITS->"""
                    SELECT 1 FROM mdm_sku WHERE tenant_code=:tenant AND deleted_at IS NULL AND single_unit_id=:id
                    UNION ALL
                    SELECT 1 FROM mdm_unit_plan WHERE tenant_code=:tenant AND deleted_at IS NULL AND base_unit=:code
                    UNION ALL
                    SELECT 1 FROM mdm_unit_line l JOIN mdm_unit_plan p ON p.tenant_code=l.tenant_code AND p.id=l.plan_id
                    WHERE l.tenant_code=:tenant AND p.deleted_at IS NULL AND (l.unit_code=:code OR l.unit_label=:name)
                    """;
            default->null;
        };
        return query!=null&&store.count("SELECT EXISTS("+query+")",
                map("tenant",tenant,"id",id,"code",str(record,"code"),"name",str(record,"name")))>0;
    }

    @Transactional
    public void importRows(SystemGateway.Actor actor,MdmDefinitions def,List<Map<String,Object>> rows){
        actor.require(def.permission+":create");
        if(def==MdmDefinitions.NUMBERING)throw MdmException.bad("编码规则请在页面逐项修改");
        if(rows.isEmpty()||rows.size()>500)throw MdmException.bad("每次可导入 1 至 500 条");
        for(int i=0;i<rows.size();i++){
            try{save(actor,def,null,rows.get(i),true);}
            catch(MdmException e){throw MdmException.bad("第 "+(i+2)+" 行："+e.getMessage());}
            catch(org.springframework.dao.DuplicateKeyException e){throw MdmException.conflict("第 "+(i+2)+" 行编码或名称重复，导入已回滚");}
        }
    }

    private Map<String,Object> fields(SystemGateway.Actor actor,MdmDefinitions def,Map<String,Object> input,Map<String,Object> old){
        String recordCode;
        if (def == MdmDefinitions.WAREHOUSE_TYPES && old != null) {
            recordCode = text(input, "code", 40, true);
        } else if (def == MdmDefinitions.SINGLE_UNITS && old != null) {
            recordCode = text(input, "code", 100, true);
        } else if (def == MdmDefinitions.UNITS && str(input,"code").isBlank() && old == null) {
            recordCode = "UNIT-" + uuid().substring(0,8).toUpperCase(Locale.ROOT);
        } else {
            recordCode = code(input);
        }
        if (def == MdmDefinitions.WAREHOUSE_TYPES && recordCode.length() > 40)
            throw MdmException.bad("仓库分类编码不能超过 40 个字符");

        var values=map("code",recordCode,"name",text(input,"name",def==MdmDefinitions.PRODUCT_TYPES?80:def==MdmDefinitions.SINGLE_UNITS||def==MdmDefinitions.ATTRIBUTES||def==MdmDefinitions.ATTRIBUTE_VALUES?120:160,true),
                "enabled",!input.containsKey("enabled")||bool(input,"enabled"),
                "remark",text(input,"remark",500,false));
        for(String field:def.fields){
            boolean required=def.required.contains(field);String value=str(input,field);
            if(required&&value.isBlank())throw MdmException.bad(field+" 为必填项");
            switch(field){
                case "creditLimit"->values.put(field,decimal(input,field,BigDecimal.ZERO,new BigDecimal("100000000"),2,false));
                case "sinceDate"->values.put(field,date(input,field));
                case "defaultFlag"->values.put(field,bool(input,field)?1:null);
                case "categoryId"->values.put(field,reference(actor,def==MdmDefinitions.SUPPLIERS?MdmDefinitions.SUPPLIER_TYPES:MdmDefinitions.CLIENT_TYPES,value,old,field));
                case "attributeId"->values.put(field,reference(actor,MdmDefinitions.ATTRIBUTES,value,old,field));
                case "methodId"->values.put(field,reference(actor,MdmDefinitions.METHODS,value,old,field));
                case "departmentId"->values.put(field,reference(actor,MdmDefinitions.DEPARTMENTS,value,old,field));
                case "parentId"->{
                    if(isCategory(def))values.put(field,input.containsKey(field)?nullable(value):old==null?null:old.get(field));
                    else values.put(field,value.isBlank()?null:reference(actor,MdmDefinitions.DEPARTMENTS,value,old,field));
                }
                case "kind"->values.put(field,reference(actor,MdmDefinitions.WAREHOUSE_TYPES,value,old,field));
                case "allowDecimal"->values.put(field,bool(input,field));
                case "baseUnit"->{
                    var unit=referencedRow(actor,MdmDefinitions.SINGLE_UNITS,value,old,field);
                    values.put(field,str(unit,"code"));
                    values.put("baseLabel",str(unit,"name"));
                }
                case "uscc"->{
                    value=value.toUpperCase(Locale.ROOT);
                    if(!value.isBlank()&&!value.matches("[A-Z0-9]{18}"))throw MdmException.bad("统一社会信用代码应为18位字母或数字");
                    values.put(field,nullable(value));
                }
                case "email"->{
                    if(!value.isBlank()&&!value.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw MdmException.bad("邮箱格式不正确");
                    values.put(field,text(input,field,160,false));
                }
                case "tel","phone"->{
                    if(!value.isBlank()&&!value.matches("[0-9+()\\-\\s]{6,40}"))throw MdmException.bad("联系电话格式不正确");
                    values.put(field,text(input,field,40,required));
                }
                case "accountNo","bankNo"->{
                    if(!value.isBlank()&&!value.matches("[0-9]{6,32}"))throw MdmException.bad("银行账号应为6至32位数字");
                    values.put(field,value);
                }
                default->values.put(field,text(input,field,field.equals("address")?240:field.equals("holder")||field.equals("bank")?160:100,required));
            }
        }
        return values;
    }

    private void validateCategoryParent(SystemGateway.Actor actor,MdmDefinitions def,String id,Map<String,Object> values,Map<String,Object> old){
        String parent=str(values,"parentId");
        if(parent.isBlank())return;
        var categories=store.rows("SELECT id,code,parent_id,enabled FROM "+def.table+" WHERE "+def.condition(),def.parameters(actor.tenant()));
        var selected=categories.stream().filter(row->parent.equals(str(row,"id"))||parent.equals(str(row,"code")))
                .findFirst().orElseThrow(()->MdmException.bad("请选择有效的上级分类"));
        String selectedId=str(selected,"id");
        if(!bool(selected,"enabled")&&(old==null||!selectedId.equals(str(old,"parentId"))))
            throw MdmException.bad("上级分类已停用");
        var byId=new HashMap<String,Map<String,Object>>();
        categories.forEach(row->byId.put(str(row,"id"),row));
        Set<String> seen=new HashSet<>(Set.of(id));
        for(String ancestor=selectedId;!ancestor.isBlank();){
            if(!seen.add(ancestor))throw MdmException.bad("分类上级关系不能循环");
            var row=byId.get(ancestor);
            if(row==null)throw MdmException.bad("上级分类不存在");
            ancestor=str(row,"parentId");
        }
        values.put("parentId",selectedId);
    }

    private String dictionary(SystemGateway.Actor actor,String type,String value,Map<String,Object> old,String field){
        if(old==null||!value.equals(str(old,field)))system.activeDictionaryValue(actor,type,value);
        return value;
    }
    private String reference(SystemGateway.Actor actor,MdmDefinitions def,String value,Map<String,Object> old,String field){
        var row=referencedRow(actor,def,value,old,field);
        return str(row, referenceUsesCode(def)?"code":"id");
    }
    private boolean referenceUsesCode(MdmDefinitions def){
        return def==MdmDefinitions.WAREHOUSE_TYPES||def==MdmDefinitions.SINGLE_UNITS;
    }
    private Map<String,Object> referencedRow(SystemGateway.Actor actor,MdmDefinitions def,String value,Map<String,Object> old,String field){
        var params=def.parameters(actor.tenant());params.put("value",value);
        boolean referenceByCode = referenceUsesCode(def);
        String lookup = referenceByCode ? "code=:value" : "(id=:value OR code=:value)";
        var ref=store.one("SELECT * FROM "+def.table+" WHERE "+def.condition()+" AND "+lookup,params);
        String referenceValue=str(ref,referenceByCode?"code":"id");
        boolean available=bool(ref,"enabled");
        if(!available&&(old==null||!str(old,field).equals(referenceValue)))throw MdmException.bad("引用资料已停用");
        return ref;
    }
    private void validateDepartment(SystemGateway.Actor actor,String id,Map<String,Object> values,Map<String,Object> old){
        String parent=str(values,"parentId");Set<String> seen=new HashSet<>(Set.of(id));
        while(!parent.isBlank()){
            if(!seen.add(parent))throw MdmException.bad("部门上级关系不能循环");
            var item=store.find(MdmDefinitions.DEPARTMENTS,actor.tenant(),parent);
            if(!bool(item,"enabled"))throw MdmException.bad("上级部门已停用");
            parent=str(item,"parentId");
        }
        if(!bool(values,"enabled")){
            var params=map("tenant",actor.tenant(),"id",id);
            if(store.count("SELECT COUNT(*) FROM mdm_employee WHERE tenant_code=:tenant AND deleted_at IS NULL AND department_id=:id AND enabled=TRUE",params)>0
                    ||store.count("SELECT COUNT(*) FROM mdm_department WHERE tenant_code=:tenant AND deleted_at IS NULL AND parent_id=:id AND enabled=TRUE",params)>0)
                throw MdmException.bad("请先转移在职职员和启用的下级部门");
        }
    }
    private void validateAccount(SystemGateway.Actor actor,String id,Map<String,Object> values,Map<String,Object> old){
        boolean main=values.get("defaultFlag")!=null;
        if(main&&!bool(values,"enabled"))throw MdmException.bad("默认收付账户必须启用");
        if(old!=null&&old.get("defaultFlag")!=null&&(!main||!bool(values,"enabled")))
            throw MdmException.bad("请先将其他启用账户设为默认账户");
        if(main)store.update("UPDATE mdm_company_account SET default_flag=NULL,version=version+1 WHERE tenant_code=:tenant AND id<>:id AND default_flag=1",map("tenant",actor.tenant(),"id",id));
        else if(bool(values,"enabled")&&store.count("SELECT COUNT(*) FROM mdm_company_account WHERE tenant_code=:tenant AND default_flag=1",map("tenant",actor.tenant()))==0)
            values.put("defaultFlag",1);
    }
    private void validateUnits(SystemGateway.Actor actor,String id,Map<String,Object> values,Map<String,Object> input,Map<String,Object> old){
        var existing=unitLines(actor.tenant(),List.of(id)).getOrDefault(id,List.of());
        boolean used=store.count("SELECT COUNT(*) FROM mdm_sku WHERE tenant_code=:tenant AND deleted_at IS NULL AND unit_plan_id=:id",map("tenant",actor.tenant(),"id",id))>0;
        if(used&&!str(values,"baseUnit").equals(str(old,"baseUnit")))throw MdmException.bad("被商品引用的基本单位不可更改");
        Set<String> names=new HashSet<>(Set.of(str(values,"baseLabel").toLowerCase(Locale.ROOT)));
        Set<String> codes=new HashSet<>(Set.of(str(values,"baseUnit")));
        Set<BigDecimal> factors=new HashSet<>(Set.of(BigDecimal.ONE));
        List<Map<String,Object>> lines=unitInput(input);
        var singleUnits=store.rows("SELECT code,name,enabled,allow_decimal FROM mdm_single_unit WHERE tenant_code=:tenant AND deleted_at IS NULL",map("tenant",actor.tenant()));
        if(used&&lines.size()<existing.size())throw MdmException.bad("被引用的换算行不能删除");
        for(int i=0;i<lines.size();i++){
            var line=lines.get(i);
            var previous=i<existing.size()?existing.get(i):Map.<String,Object>of();
            String submittedCode=str(line,"unitCode");
            String submittedLabel=str(line,"unitLabel");
            var selected=conversionUnit(singleUnits,line);
            var previousUnit=conversionUnit(singleUnits,previous);
            BigDecimal ratio=str(line,"unitsPerBase").isBlank()?null:
                    decimal(line,"unitsPerBase",new BigDecimal("0.000001"),new BigDecimal("1000000"),12,true);
            BigDecimal factor=ratio==null?decimal(line,"factor",new BigDecimal("0.000001"),new BigDecimal("1000000"),12,true):
                    BigDecimal.ONE.divide(ratio,12,java.math.RoundingMode.HALF_UP);
            boolean sameUnit=!previous.isEmpty()&&(selected!=null&&previousUnit!=null
                    ? str(selected,"code").equals(str(previousUnit,"code"))
                    : submittedCode.equals(str(previous,"unitCode"))&&submittedLabel.equals(str(previous,"unitLabel")));
            boolean same=sameUnit&&factor.compareTo(
                    decimal(previous,"factor",BigDecimal.ZERO,new BigDecimal("1000000"),12,false))==0;
            if(used&&i<existing.size()&&!same)throw MdmException.bad("已引用的换算关系不可修改，只能追加");
            if(used&&i<existing.size()||same&&(selected==null||!bool(selected,"enabled"))){
                // Keep legacy, locked or retired units with their original snapshot.
                line.clear();
                line.putAll(previous);
            }else{
                if(selected==null||!bool(selected,"enabled"))throw MdmException.bad("请选择启用的单计量单位");
                String label=str(selected,"name");
                if(label.length()>100)throw MdmException.bad("换算单位名称不能超过 100 个字符");
                if(!bool(selected,"allowDecimal")){
                    if(ratio==null){
                        BigDecimal integer=BigDecimal.ONE.divide(factor,0,java.math.RoundingMode.HALF_UP);
                        if(integer.signum()<=0||BigDecimal.ONE.divide(integer,12,java.math.RoundingMode.HALF_UP).compareTo(factor)!=0)
                            throw MdmException.bad(label+"不允许小数，请输入整数换算数量");
                        ratio=integer;
                    }
                    if(ratio.stripTrailingZeros().scale()>0)
                        throw MdmException.bad(label+"不允许小数，请输入整数换算数量");
                }
                line.put("unitCode",str(selected,"code"));
                line.put("unitLabel",label);
                line.put("unitsPerBase",ratio);
                line.put("factor",factor);
            }
            String label=str(line,"unitLabel");
            String code=selected==null?str(line,"unitCode"):str(selected,"code");
            if(!names.add(label.toLowerCase(Locale.ROOT))||!codes.add(code)||!factors.add(factor.stripTrailingZeros()))
                throw MdmException.bad("单位名称及换算系数不能重复");
        }
        input.put("units",lines);
        input.put("preservedUnits",used?existing.size():0);
        if(old!=null)old.put("units",existing);
        if(old!=null&&!bool(values,"enabled")&&used&&store.count("SELECT COUNT(*) FROM mdm_sku WHERE tenant_code=:tenant AND deleted_at IS NULL AND unit_plan_id=:id AND enabled=TRUE",map("tenant",actor.tenant(),"id",id))>0)
            throw MdmException.bad("存在启用商品引用此计量方案，不能停用");
    }
    private Map<String,Object> conversionUnit(List<Map<String,Object>> singleUnits,Map<String,Object> line){
        String code=str(line,"unitCode"),label=str(line,"unitLabel");
        return singleUnits.stream().filter(unit->code.equals(str(unit,"code"))).findFirst()
                .orElseGet(()->singleUnits.stream().filter(unit->str(unit,"name").equals(label)||str(unit,"name").equals(code))
                        .findFirst().orElse(null));
    }
    @SuppressWarnings("unchecked")
    private List<Map<String,Object>> unitInput(Map<String,Object> input){
        if(!(input.get("units") instanceof List<?> lines))throw MdmException.bad("换算行格式不正确");
        List<Map<String,Object>> result=new ArrayList<>();
        for(Object line:lines){if(!(line instanceof Map<?,?>))throw MdmException.bad("换算行格式不正确");result.add(new LinkedHashMap<>((Map<String,Object>)line));}
        return result;
    }
    private void writeUnitLines(SystemGateway.Actor actor,String id,Map<String,Object> input){
        List<Map<String,Object>> lines=unitInput(input);
        int preserved=(int)input.get("preservedUnits");
        if(preserved==0)store.update("DELETE FROM mdm_unit_line WHERE tenant_code=:tenant AND plan_id=:id",map("tenant",actor.tenant(),"id",id));
        for(int i=preserved;i<lines.size();i++){
            var row=lines.get(i);
            store.insert("mdm_unit_line",map("tenantCode",actor.tenant(),"planId",id,"unitCode",str(row,"unitCode"),"unitLabel",str(row,"unitLabel"),"factor",row.get("factor"),"unitsPerBase",row.get("unitsPerBase"),"sortOrder",i));
        }
    }
    Map<String,List<Map<String,Object>>> unitLines(String tenant,List<String> ids){
        Map<String,List<Map<String,Object>>> result=new HashMap<>();
        if(!ids.isEmpty())store.rows("SELECT plan_id,unit_code,unit_label,factor,units_per_base FROM mdm_unit_line WHERE tenant_code=:tenant AND plan_id IN (:ids) ORDER BY plan_id,sort_order",map("tenant",tenant,"ids",ids)).forEach(row->result.computeIfAbsent(str(row,"planId"),k->new ArrayList<>()).add(row));
        return result;
    }
    private void prepareWarehouseCategories(SystemGateway.Actor actor,MdmDefinitions def){
        if(def!=MdmDefinitions.STORES&&def!=MdmDefinitions.WAREHOUSE_TYPES)return;
        String tenant=actor.tenant();
        var missing=store.rows("""
                SELECT DISTINCT w.kind,COALESCE(o.name,w.kind) AS name,COALESCE(o.enabled,TRUE) AS enabled
                FROM mdm_warehouse w LEFT JOIN mdm_reference_option o
                  ON o.option_type='WAREHOUSE' AND o.code=w.kind
                WHERE w.tenant_code=:tenant AND w.deleted_at IS NULL AND NOT EXISTS (
                    SELECT 1 FROM mdm_warehouse_category c
                    WHERE c.tenant_code=w.tenant_code AND c.code=w.kind
                )
                """,map("tenant",tenant));
        if(missing.isEmpty())return;
        for(var row:missing){
            String code=str(row,"kind");
            store.update("""
                    INSERT IGNORE INTO mdm_warehouse_category(id,tenant_code,code,name,enabled)
                    VALUES(:id,:tenant,:code,:name,:enabled)
                    """,map("id",uuid(),"tenant",tenant,"code",code,
                             "name",str(row,"name"),"enabled",bool(row,"enabled")));
        }
    }

    void decorate(SystemGateway.Actor actor,MdmDefinitions def,List<Map<String,Object>> rows,boolean full){
        String tenant=actor.tenant();
        if(def==MdmDefinitions.UNITS){
            var lines=unitLines(tenant,store.ids(rows,"id"));
            rows.forEach(row->row.put("units",lines.getOrDefault(str(row,"id"),List.of())));
            counts(rows,tenant,"mdm_sku","unit_plan_id","usedCount",null);
        }
        if(def==MdmDefinitions.STORES){
            var codes=store.ids(rows,"kind");
            if(!codes.isEmpty()){
                var labels=new HashMap<String,String>();
                store.rows("SELECT code,name FROM mdm_warehouse_category WHERE tenant_code=:tenant AND code IN (:codes)",
                        map("tenant",tenant,"codes",codes)).forEach(row->labels.put(str(row,"code"),str(row,"name")));
                rows.forEach(row->row.put("kindName",labels.getOrDefault(str(row,"kind"),str(row,"kind"))));
            }
            counts(rows,tenant,"mdm_sku","warehouse_id","linkedCount",null);
        }
        if(isCategory(def))enrich(rows,tenant,def.table,"parentId","parentName");
        if(def==MdmDefinitions.PRODUCT_TYPES&&!rows.isEmpty()){
            var totals=new HashMap<String,Object>();
            store.rows("""
                    SELECT p.category_id,COUNT(*) AS n FROM mdm_product p JOIN mdm_sku s ON s.tenant_code=p.tenant_code AND s.product_id=p.id
                    WHERE p.tenant_code=:tenant AND s.deleted_at IS NULL AND p.category_id IN (:ids) GROUP BY p.category_id
                    """,map("tenant",tenant,"ids",store.ids(rows,"id"))).forEach(row->totals.put(str(row,"categoryId"),row.get("n")));
            rows.forEach(row->row.put("linkedCount",totals.getOrDefault(str(row,"id"),0)));
        }
        if(def==MdmDefinitions.WAREHOUSE_TYPES)
            counts(rows,tenant,"mdm_warehouse","kind","linkedCount",null,"code");
        if(def==MdmDefinitions.SUPPLIER_TYPES||def==MdmDefinitions.CLIENT_TYPES)counts(rows,tenant,"mdm_partner","category_id","linkedCount",null);
        if(def==MdmDefinitions.DEPARTMENTS){
            enrich(rows,tenant,"mdm_department","parentId","parentName");
            counts(rows,tenant,"mdm_employee","department_id","linkedCount","enabled=TRUE");
        }
        if(def==MdmDefinitions.EMPLOYEES)enrich(rows,tenant,"mdm_department","departmentId","departmentName");
        if(isPartner(def)){
            enrich(rows,tenant,"mdm_partner_category","categoryId","categoryName");enrich(rows,tenant,"mdm_payment_method","methodId","methodName");
            rows.forEach(row->{row.remove("grade");row.remove("relationship");});
            if(!full)rows.forEach(row->row.put("bankNo",masked(str(row,"bankNo"))));
        }
        if(def==MdmDefinitions.ACCOUNTS)rows.forEach(row->{row.put("defaultFlag",row.get("defaultFlag")!=null);if(!full)row.put("accountNo",masked(str(row,"accountNo")));});
    }
    private void enrich(List<Map<String,Object>> rows,String tenant,String table,String ref,String label){
        var indexed=store.index(table,tenant,store.ids(rows,ref),"id,name");
        rows.forEach(row->{var target=indexed.get(str(row,ref));row.put(label,target==null?"":str(target,"name"));});
    }
    private void counts(List<Map<String,Object>> rows,String tenant,String table,String field,String result,String extra){
        counts(rows,tenant,table,field,result,extra,"id");
    }
    private void counts(List<Map<String,Object>> rows,String tenant,String table,String field,String result,String extra,String key){
        List<String> ids=store.ids(rows,key);if(ids.isEmpty())return;
        var totals=new HashMap<String,Object>();
        store.rows("SELECT "+field+" AS ref_id,COUNT(*) AS n FROM "+table+" WHERE tenant_code=:tenant AND deleted_at IS NULL AND "+field+" IN (:ids)"+(extra==null?"":" AND "+extra)+" GROUP BY "+field,map("tenant",tenant,"ids",ids)).forEach(row->totals.put(str(row,"refId"),row.get("n")));
        rows.forEach(row->row.put(result,totals.getOrDefault(str(row,key),0)));
    }
    static boolean isPartner(MdmDefinitions def){return def==MdmDefinitions.SUPPLIERS||def==MdmDefinitions.CUSTOMERS;}
    static boolean isCategory(MdmDefinitions def){
        return def==MdmDefinitions.WAREHOUSE_TYPES||def==MdmDefinitions.SUPPLIER_TYPES||def==MdmDefinitions.CLIENT_TYPES||def==MdmDefinitions.PRODUCT_TYPES;
    }

    @Transactional
    public Map<String,Object> categoryTree(SystemGateway.Actor actor,MdmDefinitions def){
        if(!isCategory(def))throw MdmException.bad("该资料不是分类目录");
        actor.require(def.permission+":read");
        prepareWarehouseCategories(actor,def);
        var categories=store.rows("SELECT id,code,name,enabled,parent_id FROM "+def.table+" WHERE "+def.condition()+" ORDER BY name,code",def.parameters(actor.tenant()));
        MdmDefinitions memberDef=switch(def){
            case WAREHOUSE_TYPES->MdmDefinitions.STORES;
            case PRODUCT_TYPES->MdmDefinitions.PRODUCTS;
            case SUPPLIER_TYPES->MdmDefinitions.SUPPLIERS;
            case CLIENT_TYPES->MdmDefinitions.CUSTOMERS;
            default->throw MdmException.bad("未知分类目录");
        };
        List<Map<String,Object>> members=List.of();
        if(actor.can(memberDef.permission+":read")){
            if(def==MdmDefinitions.PRODUCT_TYPES){
                members=store.rows("""
                        SELECT s.id,s.code,p.name,s.enabled,p.category_id
                        FROM mdm_sku s JOIN mdm_product p ON p.tenant_code=s.tenant_code AND p.id=s.product_id
                        WHERE s.tenant_code=:tenant AND s.deleted_at IS NULL AND p.category_id IS NOT NULL
                        ORDER BY p.name,s.code
                        """,map("tenant",actor.tenant()));
            }else if(def==MdmDefinitions.WAREHOUSE_TYPES){
                members=store.rows("""
                        SELECT w.id,w.code,w.name,w.enabled,c.id AS category_id
                        FROM mdm_warehouse w JOIN mdm_warehouse_category c ON c.tenant_code=w.tenant_code AND c.code=w.kind
                        WHERE w.tenant_code=:tenant AND w.deleted_at IS NULL AND c.deleted_at IS NULL
                        ORDER BY w.name,w.code
                        """,map("tenant",actor.tenant()));
            }else{
                members=store.rows("SELECT id,code,name,enabled,category_id FROM "+memberDef.table+" WHERE "+memberDef.condition()+" ORDER BY name,code",memberDef.parameters(actor.tenant()));
            }
        }
        return map("categories",categories,"members",members);
    }

    @Transactional
    public Map<String,Object> references(SystemGateway.Actor actor,String context){
        boolean doc=NumberingService.CATALOG.containsKey(context);
        actor.require(context+(doc?":create":":read"));
        List<MdmDefinitions> deps=switch(context){
            case "master"->List.of(MdmDefinitions.SINGLE_UNITS,MdmDefinitions.UNITS,MdmDefinitions.STORES,MdmDefinitions.SUPPLIERS,MdmDefinitions.PRODUCT_TYPES,MdmDefinitions.ATTRIBUTES);
            case "attributes"->List.of(MdmDefinitions.ATTRIBUTES,MdmDefinitions.ATTRIBUTE_VALUES);
            case "providers"->List.of(MdmDefinitions.SUPPLIER_TYPES,MdmDefinitions.METHODS);
            case "customers"->List.of(MdmDefinitions.CLIENT_TYPES,MdmDefinitions.METHODS);
            case "departments","employees"->List.of(MdmDefinitions.DEPARTMENTS);
            case "measures"->List.of(MdmDefinitions.SINGLE_UNITS);
            case "stores"->List.of(MdmDefinitions.WAREHOUSE_TYPES);
            case "warehouseTypes","supplierTypes","clientTypes","productTypes","singleUnits","bankFiles","expenses","incomes","methods","numbering"->List.of();
            default->{
                if(!doc)throw MdmException.bad("未知引用场景");
                yield List.of(MdmDefinitions.PRODUCTS,MdmDefinitions.STORES,MdmDefinitions.SUPPLIERS,MdmDefinitions.CUSTOMERS,MdmDefinitions.EMPLOYEES,MdmDefinitions.DEPARTMENTS,MdmDefinitions.METHODS);
            }
        };
        var result=new LinkedHashMap<String,Object>();
        for(var def:deps){
            if(def==MdmDefinitions.PRODUCTS){result.put(def.endpoint,products.options(actor));continue;}
            prepareWarehouseCategories(actor,def);
            String extra=switch(def){
                case UNITS->",base_unit,base_label";
                case EMPLOYEES->",department_id";
                case SINGLE_UNITS->",allow_decimal";
                case WAREHOUSE_TYPES,SUPPLIER_TYPES,CLIENT_TYPES,PRODUCT_TYPES->",parent_id";
                case ATTRIBUTES->",version,remark";
                case ATTRIBUTE_VALUES->",attribute_id,version,remark";
                default->"";
            };
            var rows=store.rows("SELECT id,code,name,enabled"+extra+" FROM "+def.table+" WHERE "+def.condition()+(doc?" AND enabled=TRUE":"")+" ORDER BY name,code",def.parameters(actor.tenant()));
            if(def==MdmDefinitions.UNITS){var lines=unitLines(actor.tenant(),store.ids(rows,"id"));rows.forEach(r->r.put("units",lines.getOrDefault(str(r,"id"),List.of())));}
            result.put(def.endpoint,rows);
        }
        return result;
    }
}
