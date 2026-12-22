package com.relay.mdm;

import java.util.*;

public enum MdmDefinitions {
    STORES("stores","stores","mdm_warehouse",null,null,"kind manager tel address","kind manager","manager tel address"),
    WAREHOUSE_TYPES("warehouse-types","warehouseTypes","mdm_warehouse_category",null,null,"parentId","",""),
    ACCOUNTS("accounts","bankFiles","mdm_company_account",null,null,"holder bank accountNo defaultFlag","holder bank accountNo","holder bank"),
    SUPPLIER_TYPES("supplierTypes","supplierTypes","mdm_partner_category","category_type","SUPPLIER","parentId","",""),
    CLIENT_TYPES("clientTypes","clientTypes","mdm_partner_category","category_type","CUSTOMER","parentId","",""),
    SUPPLIERS("providers","providers","mdm_partner","partner_type","SUPPLIER","categoryId contact tel email region sinceDate methodId creditLimit uscc bank bankNo address owner","categoryId contact tel sinceDate methodId","contact tel email region uscc"),
    CUSTOMERS("customers","customers","mdm_partner","partner_type","CUSTOMER","categoryId contact tel email region sinceDate methodId creditLimit uscc bank bankNo address owner","categoryId contact tel sinceDate methodId","contact tel email region uscc"),
    DEPARTMENTS("departments","departments","mdm_department",null,null,"parentId owner","","owner"),
    EMPLOYEES("employees","employees","mdm_employee",null,null,"departmentId job phone","departmentId","job phone"),
    EXPENSES("expenses","expenses","mdm_cash_category","cash_type","EXPENSE","","",""),
    INCOMES("incomes","incomes","mdm_cash_category","cash_type","INCOME","","",""),
    METHODS("methods","methods","mdm_payment_method",null,null,"","",""),
    SINGLE_UNITS("single-units","singleUnits","mdm_single_unit",null,null,"allowDecimal","",""),
    UNITS("unit-plans","measures","mdm_unit_plan",null,null,"baseUnit","baseUnit","baseUnit"),
    PRODUCT_TYPES("product-types","productTypes","mdm_product_category",null,null,"parentId","",""),
    ATTRIBUTES("attributes","attributes","mdm_attribute",null,null,"","",""),
    ATTRIBUTE_VALUES("attribute-values","attributes","mdm_attribute_value",null,null,"attributeId","attributeId",""),
    PRODUCTS("products","master","mdm_sku",null,null,"","",""),
    NUMBERING("numbering","numbering","mdm_number_rule",null,null,"","","");

    final String endpoint,permission,table,typeColumn,typeValue;
    final List<String> fields,required,search;
    MdmDefinitions(String endpoint,String permission,String table,String typeColumn,String typeValue,String fields,String required,String search){
        this.endpoint=endpoint;this.permission=permission;this.table=table;this.typeColumn=typeColumn;this.typeValue=typeValue;
        this.fields=words(fields);this.required=words(required);this.search=words(search);
    }
    static List<String> words(String value){return value.isBlank()?List.of():List.of(value.split(" "));}
    static MdmDefinitions from(String endpoint){
        return Arrays.stream(values()).filter(d->d.endpoint.equals(endpoint)).findFirst().orElseThrow(MdmException::missing);
    }
    String condition(){
        return "tenant_code=:tenant AND deleted_at IS NULL"+(typeColumn==null?"":" AND "+typeColumn+"=:type");
    }
    Map<String,Object> parameters(String tenant){
        return MdmStore.map("tenant",tenant,"type",typeValue);
    }
}
