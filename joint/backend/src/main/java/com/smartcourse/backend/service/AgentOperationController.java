package com.smartcourse.backend.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartcourse.backend.common.*;
import com.smartcourse.backend.entity.TeachingRecord;
import java.io.*;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import static com.smartcourse.backend.service.TeachingWorkspace.*;
import static com.smartcourse.backend.service.PreparationController.level;

@RestController
@RequestMapping("/api/knowledge/v1/assistant")
@Transactional(isolation=Isolation.READ_COMMITTED)
public class AgentOperationController {
    private final TeachingWorkspace ws;
    private final TeacherOperations operations;
    private final PreparationController keys;
    private final OperationTarget target;
    AgentOperationController(TeachingWorkspace ws,TeacherOperations operations,PreparationController keys,OperationTarget target){
        this.target=target;
        this.ws=ws;this.operations=operations;this.keys=keys;
    }
    public record Policy(Map<String,String> permissions, boolean wholeCourse, long version) {}
    public record Call(String action,String requestId,Map<String,Object> args,Attachment attachment) {}
    public record Decision(boolean approve,String fingerprint) {}
    public record Attachment(String name,String mime,byte[] bytes) implements MultipartFile {
        public String getOriginalFilename(){return name;}
        public String getName(){return "file";}
        public String getContentType(){return mime;}
        public byte[] getBytes(){return bytes;}
        public boolean isEmpty(){return bytes==null||bytes.length==0;}
        public long getSize(){return bytes.length;}
        public InputStream getInputStream(){return new ByteArrayInputStream(bytes);}
        public void transferTo(File file)throws IOException{Files.write(file.toPath(),bytes);}
    }
    private static String hash(byte[] content){
        try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content));}
        catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    private static long version(TeachingRecord g){return data(g).path("policyVersion").asLong();}
    private boolean full(TeachingRecord g){
        var meta=data(g);
        Set<Long> ids=new HashSet<>();
        meta.path("classIds").forEach(x->ids.add(x.asLong()));
        if(ids.isEmpty())return level(g)<3;
        return ws.rooms(g.teacher).stream().filter(c->"OPEN".equals(c.getStatus())&&!"IMPORTED".equals(c.getClassType()))
            .allMatch(c->ids.contains(c.getId()));
    }
    @GetMapping("/operations")
    public ApiResponse<?> catalog(){
        ws.access.teacherId();
        return ApiResponse.success(operations.entries.values().stream().map(TeacherOperations.Entry::spec).toList());
    }
    @PostMapping("/grants/{id}/operations")
    public ApiResponse<?> policy(@PathVariable long id,@RequestBody Policy p){
        var g=keys.owned(id);
        check(p.version()==version(g),"授权已变化，请刷新");
        check(p.permissions()!=null && (p.permissions().isEmpty() || (p.wholeCourse()&&full(g))),"扩展操作覆盖整门课，请使用覆盖全部开放班的密钥并确认范围");
        for(var pair:p.permissions().entrySet()){
            var entry=operations.entries.get(pair.getKey());
            check(entry!=null && (!entry.spec().personal()||level(g)==4),"涉及个人记录需要深度分析权限");
            var mode=entry.spec().mode();
            check(mode.equals(pair.getValue())||("write".equals(mode)&&"confirm".equals(pair.getValue())),"不能跳过教师确认");
        }
        var meta=(ObjectNode)data(g);
        meta.set("permissions",JSON.valueToTree(p.permissions()));
        meta.put("policyVersion",p.version()+1);
        g.payload=encode(meta);
        return ApiResponse.success();
    }
    private String permission(TeachingRecord g,TeacherOperations.Entry e){
        if(e==null||e.spec().personal()&&level(g)!=4)throw ClassAccess.denied();
        String mode=data(g).path("permissions").path(e.spec().name()).asText("");
        if(!e.spec().mode().equals(mode)&&!("write".equals(e.spec().mode())&&"confirm".equals(mode)))throw ClassAccess.denied();
        return mode;
    }
    private String receiptKey(TeachingRecord g,String id){
        check(id!=null&&id.matches("[a-zA-Z0-9_-]{8,80}"),"写入需要 8 至 80 位 requestId");
        return digest(g.recordKey+"/"+id);
    }
    private Map<String,Object> receipt(TeachingRecord row){
        var n=data(row);
        return Map.of("id",row.getId(),"action",n.path("action").asText(),"requestId",n.path("requestId").asText(),
            "state",n.path("state").asText(),"expiresAt",row.expires.toString());
    }
    private Optional<TeachingRecord> findReceipt(TeachingRecord g,String key){
        return ws.records.findByTeacherAndCourseAndKindAndRecordKey(g.teacher,g.course,"OPERATION",key);
    }
    @PostMapping("/agent/operations")
    public ApiResponse<?> call(@RequestHeader("Authorization") String auth,@RequestBody Call input){
        String action=input.action();
        check(action!=null&&(operations.entries.containsKey(action)||Set.of("catalog","receipt").contains(action)),"未知教学操作");
        var g=keys.grant(auth,action);
        var meta=data(g);
        if("receipt".equals(action)){
            var row=findReceipt(g,receiptKey(g,input.requestId())).orElseThrow(ClassAccess::denied);
            var result=new LinkedHashMap<>(receipt(row));
            if("PENDING".equals(result.get("state"))&&(row.expires.isBefore(LocalDateTime.now())||data(row).path("version").asLong()!=version(g)))result.put("state","EXPIRED");
            return ApiResponse.success(result);
        }
        boolean full=full(g);
        if("catalog".equals(action)){
            var list=new ArrayList<Object>();
            if(full)for(var entry:operations.entries.values()){
                var spec=entry.spec();
                if(meta.path("permissions").has(spec.name()))
                    list.add(new TeacherOperations.Spec(spec.name(),spec.group(),spec.label(),permission(g,entry),spec.personal(),spec.inputs()));
            }
            return ApiResponse.success(list);
        }
        if(!full)throw ClassAccess.denied();
        var entry=operations.entries.get(action);
        String mode=permission(g,entry);
        var args=operations.normalize(entry,input.args()==null?Map.of():input.args());
        var file=input.attachment();
        if(file!=null)check(entry.spec().inputs().containsValue("MultipartFile")&&!file.isEmpty()&&file.getSize()<=8*1024*1024
            &&file.name()!=null&&file.name().matches("[^/\\\\\\p{Cntrl}]{1,180}")&&file.mime()!=null&&file.mime().matches("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+"),"文件名、类型不合法或超过 8 MiB");
        var bound=operations.bind(entry,args,g.teacher,file);
        if("read".equals(mode))return ApiResponse.success(operations.execute(entry,bound,g.teacher));
        String key=receiptKey(g,input.requestId());
        String content=file==null?"":Base64.getEncoder().encodeToString(file.bytes());
        String fingerprint=digest(encode(List.of(action,args,file==null?"":List.of(file.name(),file.mime(),digest(content)))));
        var old=findReceipt(g,key);
        if(old.isPresent()){
            check(fingerprint.equals(data(old.get()).path("fingerprint").asText()),"请求编号已用于其他内容");
            var repeat=new LinkedHashMap<>(receipt(old.get()));
            if("PENDING".equals(repeat.get("state"))&&(old.get().expires.isBefore(LocalDateTime.now())||data(old.get()).path("version").asLong()!=version(g)))repeat.put("state","EXPIRED");
            return ApiResponse.success(repeat);
        }
        var now=LocalDateTime.now();
        var until=g.expires!=null&&g.expires.isBefore(now.plusHours(24))?g.expires:now.plusHours(24);
        boolean pending="confirm".equals(mode);
        var n=JSON.createObjectNode().put("action",action).put("label",entry.spec().label()).put("version",version(g))
            .put("keyId",g.getId()).put("source",meta.path("label").asText()).put("requestId",input.requestId())
            .put("fingerprint",fingerprint).put("state",pending?"PENDING":"DONE");
        if(pending){
            check(encode(args).length()<=160000,"操作内容过长");
            n.put("target",target.describe(action,args,g.teacher,false));
            n.set("args",JSON.valueToTree(args));
            if(file!=null){
                n.put("fileHash",hash(file.bytes())).put("filename",file.name()).put("mime",file.mime()).put("size",file.getSize());
                ws.save(g.teacher,"OP_FILE",key,Map.of("bytes",content),until);
            }
        }
        var row=ws.save(g.teacher,"OPERATION",key,n,until);
        var result=new LinkedHashMap<>(receipt(row));
        if(!pending)result.put("result",operations.execute(entry,bound,g.teacher));
        return ApiResponse.success(result);
    }

    @GetMapping("/operations/pending")
    public ApiResponse<?> pending(){
        long teacher=ws.access.teacherId();
        var list=new ArrayList<Object>();
        var now=LocalDateTime.now();
        var grants=new HashMap<Long,TeachingRecord>();
        for(var g:ws.mine(teacher,"GRANT"))if(!data(g).path("disabled").asBoolean()&&(g.expires==null||g.expires.isAfter(now)))grants.put(g.getId(),g);
        for(var row:ws.mine(teacher,"OPERATION")){
            if(!row.expires.isAfter(now))continue;
            var n=data(row);
            var g=grants.get(n.path("keyId").asLong());
            if(g!=null&&version(g)==n.path("version").asLong()&&"PENDING".equals(n.path("state").asText()))
                list.add(Map.of("id",row.getId(),"createdAt",row.getCreatedAt(),"expiresAt",row.expires,"request",body(row)));
        }
        return ApiResponse.success(list);
    }
    @GetMapping("/operations/{id}/attachment")
    public org.springframework.http.ResponseEntity<byte[]> download(@PathVariable long id){
        long teacher=ws.access.teacherId();
        var row=ws.records.findLockedByIdAndTeacherAndCourseAndKindAndDeletedFalse(id,teacher,ws.course.courseId(),"OPERATION")
            .orElseThrow(ClassAccess::denied);
        var n=data(row);
        var g=keys.owned(n.path("keyId").asLong());
        keys.active(g.recordKey);
        check(n.has("filename")&&version(g)==n.path("version").asLong()&&"PENDING".equals(n.path("state").asText()),"附件不可用");
        var file=ws.find(teacher,"OP_FILE",row.recordKey);
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition","attachment")
            .header("Cache-Control","no-store").contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM)
            .body(Base64.getDecoder().decode(data(file).path("bytes").asText()));
    }

    @PostMapping("/operations/{id}/decision")
    public ApiResponse<?> decide(@PathVariable long id,@RequestBody Decision decision){
        long teacher=ws.access.teacherId();
        var row=ws.records.findLockedByIdAndTeacherAndCourseAndKindAndDeletedFalse(id,teacher,ws.course.courseId(),"OPERATION")
            .orElseThrow(ClassAccess::denied);
        var n=(ObjectNode)data(row);
        check("PENDING".equals(n.path("state").asText())&&row.expires.isAfter(LocalDateTime.now())
            &&n.path("fingerprint").asText().equals(decision.fingerprint()),"此项已处理或失效，请刷新");
        var g=keys.owned(n.path("keyId").asLong());
        var entry=operations.entries.get(n.path("action").asText());
        check(version(g)==n.path("version").asLong()&&"confirm".equals(permission(g,entry)),"授权已变化");
        keys.active(g.recordKey);
        var fileRow=n.has("filename")?ws.find(teacher,"OP_FILE",row.recordKey):null;
        Object output=null;
        if(decision.approve()){
            if(!full(g))throw ClassAccess.denied();
            var file=fileRow==null?null:new Attachment(n.path("filename").asText(),n.path("mime").asText(),
                Base64.getDecoder().decode(data(fileRow).path("bytes").asText()));
            if(file!=null)check(hash(file.bytes()).equals(n.path("fileHash").asText()),"附件已变化，请重新提交");
            Map<String,Object> args=JSON.convertValue(n.get("args"),new com.fasterxml.jackson.core.type.TypeReference<>(){});
            if(!target.describe(entry.spec().name(),args,teacher,true).equals(n.path("target").asText()))
                throw new BusinessException(409,"原记录已变化，请拒绝此项后按最新内容重新申请");
            output=operations.execute(entry,operations.bind(entry,operations.normalize(entry,args),teacher,file),teacher);
        }
        if(fileRow!=null){fileRow.payload="{}";fileRow.setDeleted(true);}
        n.put("state",decision.approve()?"APPROVED":"REJECTED").put("decidedAt",LocalDateTime.now().toString());
        n.remove("args");
        row.payload=encode(n);
        return ApiResponse.success(output);
    }
}
