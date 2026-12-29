package com.smartcourse.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The choice lives with the login ticket, including for grading workers. */
@RestController
@RequestMapping("/api/teacher/portable-ai")
public class PortableAi {
    private final ClassAccess access;
    private final Map<String,String> env;
    private final String url;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    record Choice(String mode,String key) {
        @Override public String toString(){return mode;}
    }
    record Route(String url,String key,boolean luna) {
        @Override public String toString(){return luna?"GPT":"Dify";}
    }
    @org.springframework.beans.factory.annotation.Autowired
    public PortableAi(ClassAccess access){this(access,System.getenv());}
    PortableAi(ClassAccess access,Map<String,String> env){
        this.access=access;
        this.env=env;
        url=env.getOrDefault("WENSHU_DIFY_URL","https://api.dify.ai/v1").replaceAll("/+$","");
    }
    private SessionTokens.AiSession session(){
        var auth=SecurityContextHolder.getContext().getAuthentication();
        return auth!=null && auth.getDetails() instanceof SessionTokens.AiSession a ? a : null;
    }
    private SessionTokens.AiSession teacher(){
        access.teacherId();
        var a=session();
        if(a==null)throw new BusinessException(401,"请重新登录");
        return a;
    }
    private String course(){return env.getOrDefault("WENSHU_OPENAI_API_KEY","").strip();}
    private String courseUrl(){return LunaClient.endpoint(env.getOrDefault("WENSHU_OPENAI_BASE_URL",LunaClient.API));}
    private String school(){return env.getOrDefault("WENSHU_SCHOOL_DIFY_KEY","").strip();}
    private Choice current(){
        var a=session();
        var selected=a==null?null:a.choice;
        return selected!=null?selected:new Choice(course().isEmpty()?"off":"course","");
    }
    private Route selected(Choice c){
        return switch(c.mode()){
            case "course" -> course().isEmpty()?null:new Route(courseUrl(),course(),true);
            case "personal" -> new Route(LunaClient.API,c.key(),true);
            case "school" -> new Route(url,school(),false);
            default -> null;
        };
    }
    Route route(){return selected(current());}
    private String host(){
        try{
            URI u=URI.create(url);
            if(u.getHost()!=null && u.getUserInfo()==null && u.getQuery()==null && u.getFragment()==null
                && u.getPath().endsWith("/v1") && ("https".equals(u.getScheme()) ||
                ("http".equals(u.getScheme()) && Set.of("localhost","127.0.0.1").contains(u.getHost()))))return u.getAuthority();
        }catch(Exception ignored){}
        return "";
    }

    @GetMapping
    public ApiResponse<Map<String,Object>> state(){
        teacher();
        var c=current();
        var scenes=new java.util.LinkedHashMap<String,Boolean>();
        var r=selected(c);
        String message="";
        boolean ready=false;
        if(r!=null){
            try{
                verify(r);
                ready=true;
            }catch(BusinessException e){message=e.getMessage();}
        }
        for(var scene:AiScene.values())scenes.put(scene.name(),ready);
        return ApiResponse.success(Map.of("active",ready,"scenes",scenes,"message",message,
            "mode",c.mode(),"courseAvailable",!course().isEmpty(),"schoolAvailable",!school().isBlank(),
            "host",r==null?"":URI.create(r.url()).getAuthority(),"schoolHost",host(),
            "courseHost",course().isEmpty()?"":URI.create(courseUrl()).getAuthority(),
            "model",r!=null&&!r.luna()?"由学校 Dify 应用指定":LunaClient.MODEL));
    }

    @DeleteMapping
    public ApiResponse<Void> disconnect(){
        teacher().choice=new Choice("off","");
        return ApiResponse.success();
    }

    @PostMapping
    public ApiResponse<Void> connect(@RequestBody Map<String,String> body){
        var a=teacher();
        String mode=body.getOrDefault("mode","");
        if(!"true".equals(body.get("confirm")) ||
            !("personal".equals(mode)||("school".equals(mode)&&!host().isBlank()&&!school().isEmpty())
                ||("course".equals(mode)&&!course().isEmpty())))
            throw new BusinessException(400,"请确认服务地址、资料发送范围与额度来源");
        var c=new Choice(mode,"personal".equals(mode)?body.get("key"):"");
        verify(selected(c));
        a.choice=c;
        return ApiResponse.success();
    }

    private void verify(Route route){
        String next=route.key();
        if(next==null||!next.matches("[a-zA-Z0-9._~-]{8,500}"))
            throw new BusinessException(400,"请核对 API Key");
        if(route.luna()){
            LunaClient.check(route.url(),next);
            return;
        }
        try{
            var request=HttpRequest.newBuilder(URI.create(route.url()+"/parameters")).timeout(Duration.ofSeconds(8))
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
    }
}
