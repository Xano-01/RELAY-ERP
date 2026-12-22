package com.relay.mdm;

import com.aliyun.oss.*;
import com.aliyun.oss.common.auth.DefaultCredentialProvider;
import com.aliyun.oss.common.comm.SignVersion;
import com.aliyun.oss.model.ObjectMetadata;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
class ProductImages {
    private static final int MAX_BYTES=5*1024*1024;
    private final OSS client;
    private final String bucket;

    ProductImages(@Value("${relay.oss.endpoint}") String endpoint,@Value("${relay.oss.region}") String region,
                  @Value("${relay.oss.bucket}") String bucket,@Value("${relay.oss.access-key-id}") String id,
                  @Value("${relay.oss.access-key-secret}") String secret){
        this.bucket=bucket;
        if(id.isBlank()||secret.isBlank()){client=null;return;}
        var config=new ClientBuilderConfiguration();
        config.setSignatureVersion(SignVersion.V4);
        config.setConnectionTimeout(5000);
        config.setSocketTimeout(20000);
        config.setMaxErrorRetry(1);
        client=OSSClientBuilder.create().endpoint(endpoint).region(region)
                .credentialsProvider(new DefaultCredentialProvider(id,secret)).clientConfiguration(config).build();
    }

    String upload(SystemGateway.Actor actor,MultipartFile file){
        if(client==null)throw new MdmException(503,"MDM.IMAGE.CONFIG","图片服务器未配置");
        if(file.isEmpty()||file.getSize()>MAX_BYTES)throw MdmException.bad("请选择不超过5 MB的图片");
        try{
            byte[] bytes=file.getBytes();
            String type=imageType(bytes);
            String extension=switch(type){case "image/jpeg"->"jpg";case "image/png"->"png";case "image/gif"->"gif";default->"webp";};
            String key=prefix(actor.tenant())+UUID.randomUUID()+"."+extension;
            var metadata=new ObjectMetadata();
            metadata.setContentType(type);
            metadata.setContentLength(bytes.length);
            metadata.setCacheControl("private, max-age=900");
            client.putObject(bucket,key,new ByteArrayInputStream(bytes),metadata);
            return key;
        }catch(IOException e){throw MdmException.bad("读取图片失败");}
        catch(OSSException e){throw new MdmException(503,"MDM.IMAGE.OSS","图片服务器上传失败（"+e.getErrorCode()+"）");}
        catch(ClientException e){throw new MdmException(503,"MDM.IMAGE.NETWORK","图片服务器暂不可用");}
    }

    String url(String tenant,String key){
        if(client==null||key.isBlank()||!key.startsWith(prefix(tenant)))return null;
        return client.generatePresignedUrl(bucket,key,Date.from(Instant.now().plusSeconds(1800))).toExternalForm();
    }

    void discard(String key){
        if(client!=null&&!key.isBlank()){
            try{client.deleteObject(bucket,key);}
            catch(OSSException|ClientException ignored){}
        }
    }

    private static String prefix(String tenant){return "products/"+ProductAttributes.digest(tenant).substring(0,24)+"/";}
    static String imageType(byte[] b){
        if(b.length>=8&&(b[0]&255)==0x89&&b[1]=='P'&&b[2]=='N'&&b[3]=='G'&&b[4]==13&&b[5]==10&&b[6]==26&&b[7]==10)return "image/png";
        if(b.length>=3&&(b[0]&255)==0xff&&(b[1]&255)==0xd8&&(b[2]&255)==0xff)return "image/jpeg";
        if(b.length>=6&&b[0]=='G'&&b[1]=='I'&&b[2]=='F'&&b[3]=='8'&&(b[4]=='7'||b[4]=='9')&&b[5]=='a')return "image/gif";
        if(b.length>=12&&b[0]=='R'&&b[1]=='I'&&b[2]=='F'&&b[3]=='F'&&b[8]=='W'&&b[9]=='E'&&b[10]=='B'&&b[11]=='P')return "image/webp";
        throw MdmException.bad("请选择 JPG、PNG、GIF 或 WebP 图片");
    }
    @PreDestroy void close(){if(client!=null)client.shutdown();}
}
