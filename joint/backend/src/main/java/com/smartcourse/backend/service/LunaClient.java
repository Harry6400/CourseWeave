package com.smartcourse.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.smartcourse.backend.common.BusinessException;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** One bounded Responses request. No tools, automatic retries, file uploads, or model substitution. */
final class LunaClient {
    static final String MODEL="gpt-6-luna";
    static final String API="https://api.openai.com/v1";
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    static String endpoint(String base){
        try{
            URI u=URI.create(base.replaceAll("/+$",""));
            if(u.getHost()!=null && u.getUserInfo()==null && u.getQuery()==null && u.getFragment()==null
                && ("https".equals(u.getScheme()) || ("http".equals(u.getScheme()) && "127.0.0.1".equals(u.getHost()))))
                return u.toString();
        }catch(IllegalArgumentException ignored){}
        throw new BusinessException(400,"课程模型地址无效，请联系部署人员");
    }

    private static JsonNode send(String key,HttpRequest.Builder request) {
        try{
            var res=HTTP.send(request.header("Authorization","Bearer "+key).build(),HttpResponse.BodyHandlers.ofInputStream());
            try(var in=res.body()){
                if(res.statusCode()!=200)throw AiErrors.http(res.statusCode(),"");
                var raw=in.readNBytes(DirectModelClient.MAX_BYTES+1);
                if(raw.length>DirectModelClient.MAX_BYTES)throw AiErrors.invalid();
                return DirectModelClient.JSON.readTree(raw);
            }
        }catch(HttpTimeoutException e){throw AiErrors.timeout();}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw AiErrors.stopped();}
        catch(IOException|IllegalArgumentException e){throw AiErrors.network();}
    }
    static void check(String base,String key){
        var data=send(key,HttpRequest.newBuilder(URI.create(endpoint(base)+"/models/"+MODEL))
                .timeout(Duration.ofSeconds(8)).GET());
        if(data==null||!MODEL.equals(data.path("id").asText()))throw AiErrors.unavailable();
    }

    static DirectModelClient.Reply generate(String base,String key,AiScene scene,String prompt,String input,int seconds,int limit){
        var body=DirectModelClient.JSON.createObjectNode().put("model",MODEL).put("store",false)
                .put("instructions",prompt).put("input",input).put("max_output_tokens",Math.max(2048,limit));
        body.putObject("reasoning").put("effort","low");
        if(scene!=AiScene.CHAT){
            // Responses requires JSON in an input message even when the instructions already mention it.
            body.put("input","按要求只返回一个 JSON 对象。以下是待处理材料：\n"+input);
            var format=body.putObject("text").putObject("format");
            if(scene==AiScene.GRAPH){
                var schema=(com.fasterxml.jackson.databind.node.ObjectNode)scene.schema.deepCopy();
                schema.put("additionalProperties",false);
                for(String list:new String[]{"nodes","edges"})
                    ((com.fasterxml.jackson.databind.node.ObjectNode)schema.at("/properties/"+list+"/items"))
                        .put("additionalProperties",false);
                var node=schema.at("/properties/nodes/items/properties");
                var edge=schema.at("/properties/edges/items/properties");
                ((com.fasterxml.jackson.databind.node.ObjectNode)edge.get("weight")).put("minimum",1).put("maximum",100);
                ((com.fasterxml.jackson.databind.node.ObjectNode)edge.get("relationType")).putArray("enum")
                    .add("PREREQUISITE").add("RELATED").add("CONTAINS");
                if(prompt.startsWith("从本次材料正文提取课程知识点")){
                    ((com.fasterxml.jackson.databind.node.ObjectNode)node.get("level")).putArray("enum").add(0);
                    ((com.fasterxml.jackson.databind.node.ObjectNode)node.get("parentCode")).put("type","null");
                }
                format.put("type","json_schema").put("name","course_graph").put("strict",true).set("schema",schema);
            }else format.put("type","json_object");
        }
        var data=send(key,HttpRequest.newBuilder(URI.create(endpoint(base)+"/responses"))
                .timeout(Duration.ofSeconds(seconds)).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(),StandardCharsets.UTF_8)));
        if(data==null||!"completed".equals(data.path("status").asText())||data.hasNonNull("error"))throw AiErrors.invalid();
        String model=data.path("model").asText();
        if(!model.equals(MODEL)&&!model.startsWith(MODEL+"-"))throw AiErrors.invalid();
        var text=new StringBuilder();
        for(var item:data.path("output")){
            if(!"message".equals(item.path("type").asText()))continue;
            for(var piece:item.path("content")){
                if("refusal".equals(piece.path("type").asText()))throw AiErrors.blocked();
                if("output_text".equals(piece.path("type").asText()))text.append(piece.path("text").asText(""));
            }
        }
        var usage=data.path("usage");
        return new DirectModelClient.Reply(text.toString(), new DirectModelClient.Usage(
            DirectModelClient.number(usage,"input_tokens"),DirectModelClient.number(usage,"output_tokens"),
            DirectModelClient.number(usage.path("output_tokens_details"),"reasoning_tokens"),
            DirectModelClient.number(usage,"total_tokens")),200);
    }
}
