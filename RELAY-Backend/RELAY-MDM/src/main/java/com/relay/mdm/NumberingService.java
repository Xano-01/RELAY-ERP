package com.relay.mdm;

import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.relay.mdm.MdmStore.*;

@Service
public class NumberingService {
    static final Map<String,String[]> CATALOG=new LinkedHashMap<>();
    static {
        String[] items={"pr|采购申请|PR","rfq|询价单|RFQ","offers|供应商报价|QT","bid|比价单|CMP","porder|采购订单|PO","pret|采购退货|PRT","loss|采购损耗|PL","pinv|采购发票|PI","supplierStmt|供应商对账|PS","quote|销售报价|SQ","sorder|销售订单|SO","noticeShip|发货通知|DN","sret|销售退货|SRT","sinv|销售发票|SI","clientStmt|客户对账|CS","receipt|收货单|GR","quality|质检单|QC","inbound|入库单|IN","outbound|出库单|OUT","returnIn|退货入库|RIN","returnOut|退货出库|ROUT","relocate|调拨单|TR","revalue|成本调整|CV","assembly|组装单|ASM","dismantle|拆卸单|DS","damage|报损单|DM","check|盘点单|PD","ar|应收单|AR","ap|应付单|AP","payReq|付款申请|PA","receipts|收款单|RC","payments|付款单|PM","writeoffs|核销单|WO","convert|应付转应收|APAR","convertBack|应收转应付|ARAP","offset|应收应付冲抵|OFF","refunds|退款单|REF"};
        for(String item:items){String[] p=item.split("\\|");CATALOG.put(p[0],new String[]{p[1],p[2]});}
    }
    private final MdmStore store;
    private final SystemGateway system;
    NumberingService(MdmStore store,SystemGateway system){this.store=store;this.system=system;}
    private void ensure(String tenant){
        if(store.count("SELECT COUNT(*) FROM mdm_number_rule WHERE tenant_code=:tenant",map("tenant",tenant))>=CATALOG.size())return;
        store.lock(tenant);
        @SuppressWarnings("unchecked") Map<String,Object>[] rows=CATALOG.entrySet().stream().map(e->map("tenant",tenant,"type",e.getKey(),"name",e.getValue()[0],"prefix",e.getValue()[1])).toArray(Map[]::new);
        store.db.batchUpdate("INSERT IGNORE INTO mdm_number_rule(tenant_code,document_type,name,prefix,period,width,next_number) VALUES(:tenant,:type,:name,:prefix,'MONTH',4,1)",rows);
    }
    private Map<String,Object> decorate(Map<String,Object> row){
        row.put("id",row.get("documentType"));row.put("example",format(row,LocalDate.now()));return row;
    }
    MasterDataService.Page list(SystemGateway.Actor actor,MasterDataService.Filter filter){
        ensure(actor.tenant());
        var params=map("tenant",actor.tenant(),"keyword","%"+filter.keyword()+"%","limit",filter.pageSize(),"offset",filter.offset());
        String where="tenant_code=:tenant AND (name LIKE :keyword OR prefix LIKE :keyword)";
        long total=store.count("SELECT COUNT(*) FROM mdm_number_rule WHERE "+where,params);
        return new MasterDataService.Page(store.rows("SELECT * FROM mdm_number_rule WHERE "+where+" ORDER BY document_type LIMIT :limit OFFSET :offset",params).stream().map(this::decorate).toList(),total);
    }
    Map<String,Object> detail(SystemGateway.Actor actor,String type){ensure(actor.tenant());return decorate(store.one("SELECT * FROM mdm_number_rule WHERE tenant_code=:tenant AND document_type=:type",map("tenant",actor.tenant(),"type",type)));}
    Map<String,Object> save(SystemGateway.Actor actor,String type,Map<String,Object> input){
        var old=detail(actor,type);
        String prefix=text(input,"prefix",12,true).toUpperCase(Locale.ROOT);
        if(!prefix.matches("[A-Z][A-Z0-9]{0,11}"))throw MdmException.bad("前缀应为字母及数字");
        String period=text(input,"period",32,true);system.activeDictionaryValue(actor,"mdm_number_period",period);
        int width=integer(input,"width",2,9,true),next=integer(input,"nextNumber",1,999999999,true);
        if(next<Long.parseLong(str(old,"nextNumber")))throw MdmException.bad("下一流水号不能小于当前流水号");
        int changed=store.update("UPDATE mdm_number_rule SET prefix=:prefix,period=:period,width=:width,next_number=:next,customized=TRUE,version=version+1 WHERE tenant_code=:tenant AND document_type=:type AND version=:version",map("prefix",prefix,"period",period,"width",width,"next",next,"tenant",actor.tenant(),"type",type,"version",version(input)));
        if(changed!=1)throw MdmException.conflict("编码规则已修改，请刷新");
        var row=detail(actor,type);store.audit(actor,"numbering",type,"UPDATE",old,row);return row;
    }
    @org.springframework.transaction.annotation.Transactional
    public String issue(SystemGateway.Actor actor,String type,Map<String,Object> input){
        if(!CATALOG.containsKey(type))throw MdmException.bad("未知单据类型");
        actor.require(type+":create");store.lock(actor.tenant());String documentId=text(input,"documentId",64,true);
        var params=map("tenant",actor.tenant(),"type",type,"id",documentId);
        var issued=store.rows("SELECT code FROM mdm_number_issue WHERE tenant_code=:tenant AND document_type=:type AND document_id=:id",params);
        if(!issued.isEmpty())return str(issued.get(0),"code");
        var rule=detail(actor,type);String code=format(rule,date(input,"date"));
        store.insert("mdm_number_issue",map("tenantCode",actor.tenant(),"documentType",type,"documentId",documentId,"code",code));
        store.update("UPDATE mdm_number_rule SET next_number=next_number+1,version=version+1 WHERE tenant_code=:tenant AND document_type=:type",params);
        return code;
    }
    private String format(Map<String,Object> row,LocalDate date){
        String period=switch(str(row,"period")){case "MONTH"->date.format(DateTimeFormatter.ofPattern("yyMM"));case "DAY"->date.format(DateTimeFormatter.BASIC_ISO_DATE);case "YEAR"->date.format(DateTimeFormatter.ofPattern("yyyy"));default->"";};
        return str(row,"prefix")+period+String.format(Locale.ROOT,"%0"+str(row,"width")+"d",Long.parseLong(str(row,"nextNumber")));
    }
}

