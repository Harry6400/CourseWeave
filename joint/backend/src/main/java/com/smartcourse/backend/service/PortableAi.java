package com.smartcourse.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One Dify application for the lifetime of this isolated, single-teacher demo. */
@Profile("portable")
@RestController
@RequestMapping("/api/teacher/portable-ai")
public class PortableAi {
    private final ClassAccess access;
    private volatile String key="";
    private final String url=System.getenv().getOrDefault("WENSHU_DIFY_URL","https://api.dify.ai/v1");
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public PortableAi(ClassAccess access){this.access=access;}
    String key(){return key;}
    String url(){return url;}

    private void check(){
        if(access.teacherId()!=41001L)throw new BusinessException(403,"仅限本机演示教师操作");
    }

    @GetMapping
    public ApiResponse<Map<String,Object>> state(){
        check();
        return ApiResponse.success(Map.of("active",!key.isBlank(),"host",URI.create(url).getAuthority()));
    }

    @DeleteMapping
    public synchronized ApiResponse<Void> disconnect(){
        check();
        key="";
        return ApiResponse.success();
    }

    @PostMapping
    public synchronized ApiResponse<Void> connect(@RequestBody Map<String,String> body){
        check();
        String next=body.get("key");
        if(next==null||!next.matches("[a-zA-Z0-9._~-]{8,500}"))
            throw new BusinessException(400,"请粘贴完整的 Dify 应用密钥");
        try{
            var request=HttpRequest.newBuilder(URI.create(url+"/parameters")).timeout(Duration.ofSeconds(12))
                .header("Authorization","Bearer "+next).GET().build();
            var res=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
            try(var in=res.body()){
                if(res.statusCode()!=200)throw new BusinessException(400,"无法验证密钥，请核对应用是否已发布并开启了 API 访问");
                var fields=new HashSet<String>();
                for(var item:new ObjectMapper().readTree(in.readNBytes(1024*1024)).path("user_input_form"))
                    for(var control:item)fields.add(control.path("variable").asText());
                if(!fields.equals(Set.of("system_prompt","chat_context")))
                    throw new BusinessException(400,"这个应用与文枢不匹配，请使用文枢教学助手的应用密钥");
            }
        }catch(BusinessException e){throw e;}
        catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            throw new BusinessException(503,"暂时无法连接 Dify，请检查网络后重试");
        }
        key=next;
        return ApiResponse.success();
    }
}
