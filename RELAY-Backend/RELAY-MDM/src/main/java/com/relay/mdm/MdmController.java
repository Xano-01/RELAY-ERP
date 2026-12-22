package com.relay.mdm;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.*;

@RestController
@RequestMapping("/api/v1/mdm")
public class MdmController {
    private final MasterDataService service;
    private final SystemGateway system;
    private final NumberingService numbering;
    private final ProductImages images;
    private final ObjectMapper mapper;
    public MdmController(MasterDataService service,SystemGateway system,NumberingService numbering,ProductImages images,ObjectMapper mapper){
        this.service=service;this.system=system;this.numbering=numbering;this.images=images;this.mapper=mapper;
    }
    @GetMapping("/health")
    public ApiResponse<String> health(){return ApiResponse.ok("UP");}
    @GetMapping("/references")
    public ApiResponse<?> references(@RequestHeader(value="Authorization",required=false)String auth,@RequestParam String context){return ApiResponse.ok(service.references(system.authenticate(auth),context));}
    @GetMapping("/{kind}")
    public ApiResponse<?> list(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind,@RequestParam(defaultValue="")String keyword,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="")String categoryId,@RequestParam(required=false)String parentId,@RequestParam(defaultValue="1")int pageNum,@RequestParam(defaultValue="20")int pageSize){
        return ApiResponse.ok(service.list(system.authenticate(auth),MdmDefinitions.from(kind),new MasterDataService.Filter(keyword,status,categoryId,parentId,Math.max(1,Math.min(pageNum,1000000)),Math.max(1,Math.min(pageSize,200))),false));
    }
    @GetMapping("/{kind}/category-tree")
    public ApiResponse<?> categoryTree(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind){
        return ApiResponse.ok(service.categoryTree(system.authenticate(auth),MdmDefinitions.from(kind)));
    }
    @GetMapping("/{kind}/export")
    public ApiResponse<?> export(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind,@RequestParam(defaultValue="")String keyword,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="")String categoryId,@RequestParam(required=false)String parentId){
        var page=service.list(system.authenticate(auth),MdmDefinitions.from(kind),new MasterDataService.Filter(keyword,status,categoryId,parentId,1,10000),true);
        if(page.total()>10000)throw MdmException.bad("请缩小查询范围后导出");return ApiResponse.ok(page.list());
    }
    @GetMapping("/{kind}/{id}")
    public ApiResponse<?> detail(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind,@PathVariable String id){return ApiResponse.ok(service.detail(system.authenticate(auth),MdmDefinitions.from(kind),id));}
    @PostMapping("/{kind}")
    public ApiResponse<?> create(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind,@RequestBody Map<String,Object> body,@RequestParam(defaultValue="false") boolean minimal){return ApiResponse.ok(service.save(system.authenticate(auth),MdmDefinitions.from(kind),null,body,minimal));}
    @DeleteMapping("/{kind}/{id}")
    public ApiResponse<?> delete(@RequestHeader(value="Authorization",required=false) String auth,
                                 @PathVariable String kind,@PathVariable String id,@RequestParam long version){
        service.delete(system.authenticate(auth),MdmDefinitions.from(kind),id,version);
        return ApiResponse.ok(null);
    }
    @PutMapping("/{kind}/{id}")
    public ApiResponse<?> edit(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind,@PathVariable String id,@RequestBody Map<String,Object> body,@RequestParam(defaultValue="false") boolean minimal){return ApiResponse.ok(service.save(system.authenticate(auth),MdmDefinitions.from(kind),id,body,minimal));}
    @PostMapping(value="/products/image-save",consumes="multipart/form-data")
    public ApiResponse<?> createProductImage(@RequestHeader(value="Authorization",required=false)String auth,@RequestParam String data,@RequestPart MultipartFile image){
        return saveImage(system.authenticate(auth),null,data,image);
    }
    @PutMapping(value="/products/{id}/image-save",consumes="multipart/form-data")
    public ApiResponse<?> editProductImage(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String id,@RequestParam String data,@RequestPart MultipartFile image){
        return saveImage(system.authenticate(auth),id,data,image);
    }
    private ApiResponse<?> saveImage(SystemGateway.Actor actor,String id,String data,MultipartFile image){
        actor.require(id==null?"master:create":"master:edit");
        Map<String,Object> input;
        try{input=mapper.readValue(data,new TypeReference<Map<String,Object>>(){});}
        catch(com.fasterxml.jackson.core.JsonProcessingException e){throw MdmException.bad("商品表单格式不正确");}
        String imageKey=images.upload(actor,image);
        try{return ApiResponse.ok(service.saveProductImage(actor,id,input,imageKey));}
        catch(RuntimeException e){images.discard(imageKey);throw e;}
    }
    @PostMapping("/{kind}/import")
    public ApiResponse<?> importList(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String kind,@RequestBody List<Map<String,Object>> body){service.importRows(system.authenticate(auth),MdmDefinitions.from(kind),body);return ApiResponse.ok(body.size());}
    @PostMapping("/numbering/{type}/issue")
    public ApiResponse<?> issue(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String type,@RequestBody Map<String,Object> body){return ApiResponse.ok(numbering.issue(system.authenticate(auth),type,body));}
}
