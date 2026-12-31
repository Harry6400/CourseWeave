package com.smartcourse.backend.service;

import com.smartcourse.backend.common.*;
import com.smartcourse.backend.controller.*;
import java.lang.reflect.*;
import java.util.*;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;
import static com.smartcourse.backend.service.TeachingWorkspace.check;

/** Explicit teacher operations. No request paths, arbitrary methods or caller-supplied identities. */
@Component
class TeacherOperations {
    record Spec(String name,String group,String label,String mode,boolean personal,Map<String,Object> inputs) {}
    record Entry(Spec spec,Class<?> controller,Method method) {}
    final Map<String,Entry> entries=new LinkedHashMap<>();
    private final ApplicationContext beans;
    private final JsonMapper mapper;

    TeacherOperations(ApplicationContext beans, JsonMapper mapper){
        this.beans=beans;
        this.mapper=mapper;
        // r = query, w = private or reversible write, c = teacher decision required.
        register("题库","question",QuestionBankController.class,false,"r export export 导出题目与答案","r template-file template 下载导入模板");
        register("学生","student",TeacherStudentController.class,true,"r export exportStudents 导出学生信息","r template-file downloadImportTemplate 学生导入模板");
        register("成绩","grade",TeacherGradeController.class,true,"r export exportTeacherGrades 导出成绩","c suggest generateStudentRecommendation 生成学习建议（可能计费）");
        register("成绩","gradebook",GradebookController.class,true,"r export export 导出成绩册");
        register("批改","grading",GradingController.class,true,"r export export 导出批改结果");
        register("学情","mastery",MasteryController.class,true,"r export export 导出掌握度");
        register("视频","video",VideoStudyController.class,true,"r export export 导出学习记录","c mark mark 设置视频标记");
        register("知识图谱","graph",KnowledgeController.class,true,"r links associations 查看关联内容");
        register("课程","course",AiController.class,false,"c outline generateCourseCatalogDraft 大纲生成目录（可能计费）","c graph generateKnowledgeGraphDraft AI构图（可能计费）");
        register("通知与消息","message",MessageController.class,true,"w read markAsRead 消息已读","c read-all markAllAsRead 会话全部已读");
        register("课程","course",CourseController.class,false,
            "r get get 查看课程","c update update 修改课程","c chapters chapters 调整章节");
        register("知识图谱","graph",KnowledgeController.class,false,
            "r get graph 查看图谱","r list list 知识点列表","r detail detail 知识点详情",
            "w add createNode 添加知识点草稿","c publish createNode 新建正式知识点","c edit updateNode 修改知识点","c move linkChapter 调整章节归属",
            "c delete deleteNode 删除知识点","c connect createEdge 添加关系","c edit-edge updateEdge 修改关系",
            "c delete-edge deleteEdge 删除关系","w adopt saveDraft 采纳图谱草稿","c init initialize 初始化图谱");
        register("题库","question",QuestionController.class,false,
            "r list listQuestions 查询题目与答案","r get getQuestion 查看题目与答案","w create createQuestion 新增题目",
            "w edit updateQuestion 修改题目","w tag supplementKnowledge 批量关联知识点","c delete deleteQuestion 删除题目");
        register("题库","question",QuestionBankController.class,false,
            "w copy copy 复制题目","c batch update 批量修改题目","w import upload 导入题目表","c init initialize 初始化公共题库");
        register("组卷","paper",ExamPaperController.class,false,
            "r list listPapers 试卷与答案","r coverage coverage 知识点覆盖","w create createPaper 创建试卷草稿",
            "w copy copy 复制试卷","w edit update 编辑试卷","w generate generate 自动组卷","c delete deletePaper 删除试卷",
            "c ai generateAiPaper AI组卷（可能计费）");
        register("组卷","paper",ExamSessionController.class,false,"c publish publish 发布考试","r history history 考试发布记录");
        register("任务","task",TaskController.class,false,
            "r list listTasks 查询任务","r get getTask 查看任务","r paper getTaskExamPaper 查看考试卷",
            "w create createTask 创建任务草稿","c publish createTask 新建并发布任务","w edit updateTask 编辑任务草稿","c update updateTask 修改或发布已有任务","c delete deleteTask 删除任务");
        register("课次与备课","lesson",TeachingController.class,false,
            "r list lessons 查看课次","w create saveLesson 新增课次","w edit saveLesson 调整课次","c cancel cancel 取消课次",
            "r sources sources 查看课件出处","r shared sharedSources 共享出处","c unshare unshare 撤回共享",
            "w inspect inspect 检查课件","c extract preview 课件构图（AI可能计费）","c adopt confirm 采纳课件构图并按选择共享",
            "r locations locations 查询资源定位","w mark mark 修改资源打标");
        register("课次与备课","lesson",LessonChanges.class,false,"r changes history 换版记录","w preview preview 换版预览","c replace confirm 采用新版课件");
        register("课堂练习","check",ClassroomChecks.class,false,
            "w preview preview 预览练习","c publish publish 开放课堂练习","c close close 结束练习","c feedback feedback 记录课堂反馈");
        register("课堂练习","check",ClassroomChecks.class,true,"r reports reports 查看课堂报告");
        register("教学资源","resource",ResourceController.class,false,
            "r list listResources 查询资源","r get getResource 查看资源","w file uploadOwnedFile 上传个人附件",
            "c upload createResource 上传班级资源","c edit updateResource 修改资源与知识点","c delete deleteResource 删除资源");
        register("教学资源","resource",ResourceController.class,true,"r tracking getResourceTracking 查看学习记录");
        register("视频","video",VideoController.class,false,
            "r list listVideos 视频列表","r get getVideo 查看视频","c upload uploadVideo 上传视频","c edit updateVideo 修改视频","c delete deleteVideo 删除视频");
        register("视频","video",VideoStudyController.class,true,"r overview overview 视频学情","r detail detail 学习明细","r analyze analyze 学习关联分析");
        register("班级","class",ClassController.class,false,
            "r list listClasses 班级与邀请码","r get getClassDetail 班级详情与邀请码","c create createClass 创建班级",
            "c edit updateClass 修改班级","c archive archiveClass 归档班级","c delete deleteClass 删除班级");
        register("班级","class",ClassController.class,true,"r students listStudents 班级名单","c add addStudent 添加学生",
            "c remove removeStudent 移出学生","c enroll addFoundationClassStudents 整班加入");
        register("学生","student",TeacherStudentController.class,true,"r list listStudents 查询学生","r get getStudent 学生资料",
            "c edit updateStudent 修改学生资料","c create createStudent 新增学生并生成初始密码","c import importStudents 导入学生名单");
        register("学情","insight",InsightsController.class,true,
            "r overview overview 班级分析","r student student 个人分析","r videos videos 视频分析","r association association 关联分析");
        register("学情","mastery",MasteryController.class,true,"r overview overview 掌握度","r heatmap heatmap 掌握热图","r detail detail 知识点明细");
        register("学情","dashboard",TeacherDashboardController.class,true,"r get getOverview 教师工作台");
        register("学情","evidence",ClassEvidence.class,true,"r get evidence 班级证据");
        register("批改","task",TaskController.class,true,"r submissions listSubmissions 查看作业提交","r attempts listExamAttempts 查看考试答卷",
            "c grade gradeSubmission 正式批改作业","c missing gradeMissingSubmission 登记缺交成绩","c release publishTaskGrades 发布任务成绩");
        register("批改","exam",QuestionController.class,true,"c grade gradeExamAttempt 正式批改考试");
        register("批改","grading",GradingController.class,true,
            "r templates templates 评分模板","r rubric rubric 查看量规","c save save 修改量规","r item item 查看作答与评分",
            "r history history 历史批改","c generate generate AI初评（可能计费）","w draft review 保存待复核评语与建议分",
            "c review review 确认或驳回批改","r stats stats 批改统计",
            "r preview preview 批量初评预览","c start start 批量初评（可能计费）","r latest latest 初评进度","c cancel cancel 取消初评");
        register("成绩","grade",GradePublicationController.class,true,"r preview preview 发布前检查","c publish publish 发布成绩",
            "r review review 查阅成绩","c correct correct 更正已发布成绩");
        register("成绩","gradebook",GradebookController.class,true,"r book book 成绩册","r detail detail 成绩明细","c weights save 修改成绩权重");
        register("成绩","grade",TeacherGradeController.class,true,"r class getClassStats 班级统计","r student getStudentStats 学生统计",
            "r analysis getClassAnalysis 班级成绩分析","r settings getCourseGradeSettings 课程设置","c settings-edit updateCourseGradeSettings 修改成绩设置","r course getCourseStats 课程统计");
        register("互动答疑","qa",QaController.class,true,
            "r list listTeacherQuestions 答疑列表","r get getQuestionDetail 答疑详情","c reply sendMessage 发送回复","c status updateQuestionStatus 修改答疑状态",
            "r meetings listTeacherMeetings 会议列表","r meeting getMeetingDetail 会议详情","c schedule createMeeting 安排会议",
            "c start startMeeting 开始会议","c end endMeeting 结束会议","c delete deleteMeeting 删除会议");
        register("通知与消息","notice",NotificationController.class,true,"r list getNotifications 查看通知","c send createNotification 发送通知",
            "w read markAsRead 标为已读","c read-all markAllAsRead 全部标为已读");
        register("通知与消息","message",MessageController.class,true,"r list getConversations 会话列表","r get getConversation 消息记录",
            "c send sendMessage 发送消息","c delete deleteConversation 删除会话");
    }

    private static String key(Parameter p){
        return p.isAnnotationPresent(RequestBody.class)?"body":p.getName();
    }
    private static Object schema(Type type,int depth){
        if(type==KnowledgeGraphService.Form.class){
            var fields=new LinkedHashMap<String,Object>();
            for(var f:KnowledgeGraphService.Form.class.getFields())fields.put(f.getName(),schema(f.getGenericType(),depth+1));
            return fields;
        }
        if(depth<3 && type instanceof Class<?> c && c.isRecord()){
            var fields=new LinkedHashMap<String,Object>();
            for(var f:c.getRecordComponents())fields.put(f.getName(),schema(f.getGenericType(),depth+1));
            return fields;
        }
        if(type instanceof ParameterizedType pt && pt.getRawType()==List.class)return List.of(schema(pt.getActualTypeArguments()[0],depth+1));
        return type instanceof Class<?> c?c.getSimpleName():"object";
    }
    private void register(String group,String prefix,Class<?> type,boolean personal,String... definitions){
        for(String line:definitions){
            var parts=line.split(" ",4);
            String name=prefix+"."+parts[1];
            var methods=Arrays.stream(type.getMethods()).filter(m->m.getName().equals(parts[2]) &&
                AnnotatedElementUtils.hasAnnotation(m,RequestMapping.class)).toList();
            if(methods.size()!=1)throw new IllegalStateException(name+" handler count: "+methods.size());
            var method=methods.get(0);
            var inputs=new LinkedHashMap<String,Object>();
            for(var p:method.getParameters()){
                if(p.isAnnotationPresent(RequestHeader.class))continue;
                inputs.put(key(p),schema(p.getParameterizedType(),0));
            }
            if(name.equals("paper.create")||name.equals("paper.edit"))inputs.put("body",schema(PaperEditingService.Form.class,0));
            if(name.equals("paper.generate"))inputs.put("body",schema(PaperSelection.Rules.class,0));
            if(name.equals("student.create")&&inputs.get("body") instanceof Map<?,?> fields)fields.remove("password");
            String mode=switch(parts[0]){case "r"->"read";case "w"->"write";default->"confirm";};
            var spec=new Spec(name,group,parts[3],mode,personal,inputs);
            if(entries.put(name,new Entry(spec,type,method))!=null)throw new IllegalStateException(name);
        }
    }

    Map<String,Object> normalize(Entry entry,Map<String,Object> args){
        var a=new LinkedHashMap<>(args);
        check(entry.spec.inputs.keySet().containsAll(a.keySet()),"参数名不匹配，请查看操作说明");
        String name=entry.spec.name;
        if(Set.of("task.create","task.edit","paper.create","paper.edit","task.publish","graph.add","graph.publish").contains(name)){
            check(a.get("body") instanceof Map,"需要 body");
            var body=(Map<?,?>)a.get("body");
            String status=name.equals("task.publish")?"PUBLISHED":name.equals("graph.publish")?"CONFIRMED":"DRAFT";
            check(!body.containsKey("status")||status.equals(body.get("status")),"请使用对应的草稿或发布操作");
            a.put("body",withStatus(body,status));
        }
        if(name.equals("student.create"))check(a.get("body") instanceof Map<?,?> m&&m.keySet().stream()
            .allMatch(Set.of("name","studentNo","email","school","college","major","classId")::contains),"初始密码仅由教师端自动生成");
        if(name.equals("student.create"))check(((Map<?,?>)a.get("body")).get("school") instanceof String school&&!school.isBlank(),"新建学生须填写学校");
        if((name.equals("grading.draft")||name.equals("grading.review")) && a.get("body") instanceof Map<?,?> fields){
            var review=new LinkedHashMap<Object,Object>(fields);
            review.putIfAbsent("share",false);
            a.put("body",review);
        }
        if(name.equals("grading.draft")){
            check(a.get("body") instanceof Map<?,?> m&&(!m.containsKey("share")||Boolean.FALSE.equals(m.get("share"))),"草稿不能共享评分明细");
            check(!a.containsKey("action")||"DRAFT".equals(a.get("action")),"仅允许待复核草稿");
            a.put("action","DRAFT");
        }
        if(entry.controller==VideoStudyController.class && entry.spec.inputs.containsKey("scope")){
            var scope=new LinkedHashMap<Object,Object>();
            if(a.get("scope") instanceof Map<?,?> values)scope.putAll(values);
            scope.put("classId",a.get("classId"));
            a.put("scope",scope);
        }
        if(name.equals("lesson.create"))check(!a.containsKey("key"),"调整课次需另行授权");
        if(name.equals("lesson.edit"))check(a.get("key") instanceof String s&&!s.isBlank(),"需要课次编号");
        return a;
    }
    private Map<Object,Object> withStatus(Map<?,?> data,String status){
        Map<Object,Object> result=new LinkedHashMap<>(data);
        result.put("status",status);
        return result;
    }

    Object[] bind(Entry entry,Map<String,Object> args,long teacher,MultipartFile file){
        var params=entry.method.getParameters();
        var values=new Object[params.length];
        for(int i=0;i<params.length;i++){
            var p=params[i];
            if(p.isAnnotationPresent(RequestHeader.class)){
                values[i]="Bearer user-"+teacher;
                continue;
            }
            if(p.getType()==MultipartFile.class){
                check(file!=null,"此操作需要 --file");
                values[i]=file;
                continue;
            }
            Object v=args.get(key(p));
            var q=p.getAnnotation(RequestParam.class);
            if(v==null && q!=null && !ValueConstants.DEFAULT_NONE.equals(q.defaultValue()))v=q.defaultValue();
            if(v==null && p.isAnnotationPresent(ModelAttribute.class))v=Map.of();
            if(v==null)check(!p.getType().isPrimitive() && !p.isAnnotationPresent(PathVariable.class)
                && (q==null||!q.required()) && (!p.isAnnotationPresent(RequestBody.class)||!p.getAnnotation(RequestBody.class).required()),"缺少参数 "+key(p));
            try{values[i]=mapper.convertValue(v,mapper.getTypeFactory().constructType(p.getParameterizedType()));}
            catch(IllegalArgumentException | tools.jackson.core.JacksonException ex){throw new BusinessException(400,"请核对参数 "+key(p));}
        }
        return values;
    }
    Object execute(Entry entry,Object[] values,long teacher){
        var previous=SecurityContextHolder.getContext();
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(teacher,null,List.of(new SimpleGrantedAuthority("ROLE_TEACHER"))));
        try{
            SecurityContextHolder.setContext(context);
            if("task.edit".equals(entry.spec.name)){
                beans.getBean(KnowledgeBindingService.class).lock();
                var id=(Long)values[1]; // TaskController.updateTask(authorization, taskId, body)
                var task=beans.getBean(com.smartcourse.backend.repository.LearningTaskRepository.class)
                    .lockTask(id).orElseThrow(ClassAccess::denied);
                if(!Objects.equals(teacher,task.getCreatorId()))throw ClassAccess.denied();
                check("DRAFT".equals(task.getStatus()),"只能直接编辑草稿，已发布任务请使用 task.update");
            }
            Object response=entry.method.invoke(beans.getBean(entry.controller),values);
            if(response instanceof org.springframework.http.ResponseEntity<?> download && download.getBody() instanceof byte[] bytes){
                String filename=download.getHeaders().getContentDisposition().getFilename();
                return Map.of("filename",Objects.requireNonNullElse(filename,"export.bin"),"base64",Base64.getEncoder().encodeToString(bytes));
            }
            var result=(ApiResponse<?>)response;
            if(!Integer.valueOf(200).equals(result.getCode()))throw new BusinessException(result.getCode(),result.getMessage());
            return result.getData();
        }catch(InvocationTargetException ex){
            if(ex.getCause() instanceof RuntimeException e)throw e;
            throw new BusinessException(400,"操作失败，请核对文件和参数");
        }catch(IllegalAccessException ex){throw new IllegalStateException(ex);}
        finally{SecurityContextHolder.setContext(previous);}
    }
}
