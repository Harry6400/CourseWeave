package com.smartcourse.backend.teaching.assistant;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AssistantRequests.*;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.reference.ReferenceService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

import static com.smartcourse.backend.teaching.assistant.AssistantService.*;
import static com.smartcourse.backend.teaching.assistant.ProposalRules.require;

/** Only prepares validated payloads for a publisher. No link to an assessment write repository. */
@Service
public class HandoffService {
    private final EntityManager em;
    private final TeacherCourseAccess access;
    private final AssistantService drafts;
    private final ReferenceService references;

    public HandoffService(EntityManager em, TeacherCourseAccess access, AssistantService drafts, ReferenceService references) {
        this.em=em;
        this.access=access;
        this.drafts=drafts;
        this.references=references;
    }

    public record TeachingPacket(String schema, Long courseId, Long classId, Long draftId, long revision,
            Long referenceId, Long graphVersion, List<Long> knowledgeNodeIds, String taskType, String title,
            String description, String aiPolicy, String probe, Integer minutes, List<QuestionDraft> questions,
            boolean published) {}
    public record LearningBrief(String schema, Long courseId, Long classId, Long draftId, long revision,
            Long graphVersion, List<Long> knowledgeNodeIds, List<String> learningGoals,
            String taskType, String title, String aiPolicy,
            String independentCheck, boolean published) {}
    public record Observation(Long id, Instant receivedAt, Outcome outcome, int unanswered, int undecided, int other,
                              String suggestion) {}
    private static Proposal confirmed(TeachingProposal d, Long revision) {
        if (!Objects.equals(d.revision,revision) || !"APPROVED".equals(d.state) || d.referenceId==null
                || !Set.of("PAPER","TASK").contains(d.kind)) {
            throw new BusinessException(409,"只接受当前已确认的任务设计或组卷草稿");
        }
        return read(d.content,Proposal.class);
    }
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Object export(String auth,Long course,Long id,Long revision,boolean brief) {
        var d=drafts.find(auth,course,id);
        var p=confirmed(d,revision);
        var selection=references.validate(auth,new KnowledgeReferenceRequest(course,d.classId,d.graphVersion,p.knowledgeNodeIds()));
        if (!selection.equals(references.get(auth,course,d.referenceId).selection()))
            throw new BusinessException(409,"引用内容或教学班已变化，请重新确认");
        if (brief) {
            return new LearningBrief("wenshu.learning-brief.v1",course,d.classId,id,d.revision,d.graphVersion,
                    p.knowledgeNodeIds(),selection.nodes().stream().map(ReferenceService.Evidence::nodeName).toList(),
                    p.taskType(),p.title(),p.aiPolicy(),
                    "撤去提示后，独立预测新情境的结果，并说明怎样验证。",false);
        }
        return new TeachingPacket("wenshu.teacher-candidate.v1",course,d.classId,id,d.revision,d.referenceId,
                d.graphVersion,p.knowledgeNodeIds(),p.taskType(),p.title(),p.description(),p.aiPolicy(),p.probe(),p.minutes(),
                p.questions().stream().filter(QuestionDraft::selected).toList(),false);
    }
    private static String identifier(String value) {
        require(value!=null && value.matches("[a-zA-Z0-9._:-]{1,80}"),"请填写任务、版次与轮次编号");
        return ProposalRules.text(value,80,true);
    }
    private static boolean count(Integer value) { return value!=null && value>=0 && value<=100000; }
    private static Observation view(TeachingOutcome entity) {
        var o=read(entity.counts,Outcome.class);
        int a=o.missedUnmatched(), b=o.missedRepeat();
        String suggestion=o.assessed()==0?"暂无可判断作答，先收一次逐行配对。"
                :a==0 && b==0 ? (o.assessed()==o.correct() ? "用新情境独立复测，另看未回应人数。" : "回查原答，先区分选键、输入数据和计数方式。")
                :a==b?"两类遗漏一样多。先请学生画出每个匹配对，再分别核对。"
                :a>b?"先追问没有匹配的左表行去了哪里，再换一条完全无匹配的记录。"
                :"先追问同一条记录能否匹配两次，再加入一笔合法的重复退款。";
        return new Observation(entity.id,entity.receivedAt,o,o.enrolled()-o.responded(),o.responded()-o.assessed(),
                o.assessed()-o.correct()-a-b,suggestion);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Observation receive(String auth,Long course,Long id,Outcome o) {
        access.lockCourse(auth,course);
        var d=drafts.find(auth,course,id);
        var p=confirmed(d,o.draftRevision());
        if (!course.equals(o.courseId()) || !d.classId.equals(o.classId()) ||
                !d.graphVersion.equals(o.graphVersion()) || !d.referenceId.equals(o.referenceId()))
            throw new BusinessException(409,"交接记录的课程、班级、图谱版本或知识点引用不一致");
        // A result belongs to the historical version. Do not remap it to today's graph.
        if (o.knowledgeNodeId()==null || !p.knowledgeNodeIds().contains(o.knowledgeNodeId()))
            throw new BusinessException(422,"反馈知识点不属于这次设计");
        require(o.stage()!=null && Set.of("OBSERVED","GUIDED","INDEPENDENT").contains(o.stage()),"请标明证据条件");
        require(count(o.enrolled()) && count(o.responded()) && count(o.assessed()) && count(o.correct())
                && count(o.missedUnmatched()) && count(o.missedRepeat()) && o.enrolled()>0
                && o.responded()<=o.enrolled() && o.assessed()<=o.responded()
                && o.correct()+o.missedUnmatched()+o.missedRepeat()<=o.assessed(),
                "人数分母不一致，漏保留和漏匹配按主要表现互斥计数");
        ProposalRules.text(o.action(),500,false);
        String binding=digest(List.of(course,d.classId,identifier(o.externalTaskId()),identifier(o.taskVersion())).toString());
        if (d.taskBinding==null) {
            if (em.createQuery("select count(p) from TeachingProposal p where p.taskBinding=:key",Long.class)
                    .setParameter("key",binding).getSingleResult()>0)
                throw new BusinessException(409,"这份外部任务已对应另一份设计，请先核实");
            d.taskBinding=binding;
        } else if (!d.taskBinding.equals(binding))
            throw new BusinessException(409,"外部任务编号或版本与首次回执不一致");
        String key=digest(List.of(identifier(o.externalTaskId()),identifier(o.taskVersion()),
                identifier(o.roundId()),o.knowledgeNodeId(),o.stage()).toString());
        var existing=em.createQuery("select o from TeachingOutcome o where o.proposalId=:id and o.observationKey=:key",
                        TeachingOutcome.class).setParameter("id",id).setParameter("key",key).getResultStream().findFirst();
        if (existing.isPresent()) {
            if (!write(o).equals(existing.get().counts)) throw new BusinessException(409,"该轮已有不同记录，请核对并改用新轮次");
            return view(existing.get());
        }
        var record=new TeachingOutcome();
        record.observationKey=key;
        record.proposalId=id;
        record.counts=write(o);
        record.receivedAt=Instant.now();
        em.persist(record);
        return view(record);
    }
    @Transactional(readOnly=true)
    public List<Observation> observations(String auth,Long course,Long id) {
        drafts.find(auth,course,id);
        return em.createQuery("select o from TeachingOutcome o where o.proposalId=:id order by o.id desc",TeachingOutcome.class)
                .setParameter("id",id).setMaxResults(100).getResultStream().map(HandoffService::view).toList();
    }
}
