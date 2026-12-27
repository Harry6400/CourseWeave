package com.smartcourse.backend.assessment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public final class ApiRequests {

    private ApiRequests() {
    }

    public record CreateQaQuestionRequest(
            @Schema(description = "班级 ID", example = "1") Long classId,
            @Schema(description = "问题标题", example = "循环变量问题") String title,
            @Schema(description = "问题内容", example = "for 循环里 i 的作用域怎么理解？") String content
    ) {
    }

    public record CreateQaMessageRequest(
            @Schema(description = "消息内容", example = "可以先画变量变化表。") String content
    ) {
    }

    public record CreateQaMeetingRequest(
            @Schema(description = "会议主题", example = "循环变量问题答疑") String topic,
            @Schema(description = "会议说明", example = "围绕循环变量和作用域做一次说明") String description,
            @Schema(description = "预约时间", example = "2026-06-26T10:00:00") LocalDateTime scheduledAt
    ) {
    }

    public record UpdateQaStatusRequest(
            @Schema(description = "状态", example = "COMPLETED") String status
    ) {
    }

    // JSON decimals must not be truncated to an unrelated, valid node, class or revision.
    public static final class TaskInteger extends ValueDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
                return context.reportInputMismatch(Long.class, "任务关联编号和图谱版本必须使用整数");
            }
            return parser.getLongValue();
        }
    }

    public record CreateTaskRequest(
            @JsonDeserialize(using = TaskInteger.class)
            @Schema(description = "班级 ID", example = "1") Long classId,
            @JsonDeserialize(using = TaskInteger.class)
            @Schema(description = "本班所属课程 ID，发布必填") Long courseId,
            @JsonDeserialize(using = TaskInteger.class)
            @Schema(description = "选点时读取的图谱版本，发布必填") Long graphVersion,
            @Schema(description = "课程目录节点 ID") Long catalogNodeId,
            @Schema(description = "创建人 ID", example = "1") Long creatorId,
            @Schema(description = "任务标题", example = "完成 Python 函数练习") String taskTitle,
            @Schema(description = "任务类型：HOMEWORK、EXAM、READING、VIDEO", example = "HOMEWORK") String taskType,
            @Schema(description = "任务说明") String description,
            @Schema(description = "关联资源 ID 列表") List<Long> resourceIds,
            @JsonDeserialize(contentUsing = TaskInteger.class)
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds,
            @Schema(description = "关联试卷 ID，测验任务使用") Long paperId,
            @Schema(description = "开始时间", example = "2026-06-22T09:00:00") LocalDateTime startAt,
            @Schema(description = "截止时间", example = "2026-06-30T23:59:59") LocalDateTime deadlineAt,
            @Schema(description = "提交方式：TEXT、FILE、BOTH、ONLINE", example = "BOTH") String submitMethod,
            @Schema(description = "总分", example = "100") BigDecimal totalScore,
            @Schema(description = "成绩构成项，如平时成绩/课程考核") String scoreComponent,
            @Schema(description = "是否允许迟交", example = "true") Boolean allowLateSubmit,
            @Schema(description = "状态：DRAFT、PUBLISHED、CLOSED", example = "PUBLISHED") String status
    ) {
    }

    public record SubmitTaskRequest(
            @Schema(description = "学生用户 ID", example = "2") Long studentId,
            @Schema(description = "提交文本") String submitText,
            @Schema(description = "提交文件地址") String submitFileUrl,
            @Schema(description = "提交文件名") String submitFileName
    ) {
    }

    public record GradeSubmissionRequest(
            @Schema(description = "得分", example = "92") BigDecimal score,
            @Schema(description = "教师评语", example = "整体完成较好，注意边界条件。") String teacherComment,
            @Schema(description = "批改教师 ID", example = "1") Long gradedBy
    ) {
    }

    public record CreateQuestionRequest(
            @Schema(description = "班级 ID", example = "1") Long classId,
            @Schema(description = "课程目录节点 ID") Long catalogNodeId,
            @Schema(description = "题型：SINGLE、MULTIPLE、FILL、SHORT、CODING", example = "SINGLE") String questionType,
            @Schema(description = "题干", example = "Python 中用于定义函数的关键字是？") String stem,
            @Schema(description = "选项，仅选择题需要，格式如 [\"A. def\", \"B. function\", \"C. class\", \"D. lambda\"]") List<String> options,
            @Schema(description = "标准答案，单选填 \"A\"，多选填 \"AB\"，填空填具体值", example = "A") String answer,
            @Schema(description = "解析") String analysis,
            @Schema(description = "难度：EASY、MEDIUM、HARD", example = "EASY") String difficulty,
            @Schema(description = "分值", example = "5") BigDecimal score,
            @Schema(description = "编程题语言", example = "python") String codingLanguage,
            @Schema(description = "编程题测试用例 JSON", example = "[{\"input\":\"1\",\"expected\":\"2\"}]") String testCases,
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds,
            @Schema(description = "创建人 ID", example = "1") Long createdBy
    ) {
    }

    public record GeneratePaperRequest(
            @Schema(description = "班级 ID", example = "1") Long classId,
            @Schema(description = "试卷标题", example = "Python 基础测验") String paperTitle,
            @Schema(description = "组卷方式：RANDOM、KNOWLEDGE_BASED、DIFFICULTY_BALANCED", example = "RANDOM") String generateType,
            @Schema(description = "总分", example = "100") BigDecimal totalScore,
            @Schema(description = "考试时长，单位分钟", example = "60") Integer durationMinutes,
            @Schema(description = "单选题数量", example = "10") Integer singleCount,
            @Schema(description = "多选题数量", example = "5") Integer multipleCount,
            @Schema(description = "填空题数量", example = "5") Integer fillCount,
            @Schema(description = "简答题数量", example = "2") Integer shortCount,
            @Schema(description = "编程题数量", example = "1") Integer codingCount,
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds,
            @Schema(description = "简单题占比", example = "0.4") BigDecimal easyRatio,
            @Schema(description = "中等题占比", example = "0.4") BigDecimal mediumRatio,
            @Schema(description = "困难题占比", example = "0.2") BigDecimal hardRatio,
            @Schema(description = "创建人 ID", example = "1") Long createdBy
    ) {
    }

    public record SubmitExamRequest(
            @Schema(description = "任务 ID", example = "1") Long taskId,
            @Schema(description = "学生用户 ID", example = "2") Long studentId,
            @Schema(description = "答题内容") List<ExamAnswer> answers
    ) {
    }

    public record ExamAnswer(
            @Schema(description = "题目 ID", example = "1") Long questionId,
            @Schema(description = "学生答案，单选填 \"A\"，多选填 \"AB\"，填空/简答填文本", example = "A") String answer
    ) {
    }

    public record UpdateTaskRequest(
            @JsonDeserialize(using = TaskInteger.class)
            @Schema(description = "重新选点时的课程 ID") Long courseId,
            @JsonDeserialize(using = TaskInteger.class)
            @Schema(description = "重新选点时的图谱版本") Long graphVersion,
            @Schema(description = "课程目录节点 ID，省略保留原值，0 解除章节关联") Long catalogNodeId,
            @Schema(description = "任务标题") String taskTitle,
            @Schema(description = "任务类型") String taskType,
            @Schema(description = "任务说明") String description,
            @Schema(description = "关联资源 ID 列表") List<Long> resourceIds,
            @JsonDeserialize(contentUsing = TaskInteger.class)
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds,
            @Schema(description = "关联试卷 ID，测验任务使用") Long paperId,
            @Schema(description = "开始时间") LocalDateTime startAt,
            @Schema(description = "截止时间") LocalDateTime deadlineAt,
            @Schema(description = "提交方式") String submitMethod,
            @Schema(description = "总分") BigDecimal totalScore,
            @Schema(description = "成绩构成项，如平时成绩/课程考核") String scoreComponent,
            @Schema(description = "是否允许迟交") Boolean allowLateSubmit,
            @Schema(description = "状态") String status
    ) {
    }

    public record UpdateQuestionRequest(
            @Schema(description = "课程目录节点 ID") Long catalogNodeId,
            @Schema(description = "题型") String questionType,
            @Schema(description = "题干") String stem,
            @Schema(description = "选项") List<String> options,
            @Schema(description = "标准答案") String answer,
            @Schema(description = "解析") String analysis,
            @Schema(description = "难度") String difficulty,
            @Schema(description = "分值") BigDecimal score,
            @Schema(description = "编程题语言") String codingLanguage,
            @Schema(description = "编程题测试用例 JSON") String testCases,
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds
    ) {
    }

    public record CreatePaperRequest(
            @Schema(description = "班级 ID", example = "1") Long classId,
            @Schema(description = "试卷标题", example = "Python 基础测验") String paperTitle,
            @Schema(description = "总分", example = "100") BigDecimal totalScore,
            @Schema(description = "考试时长，单位分钟", example = "60") Integer durationMinutes,
            @Schema(description = "组卷方式：MANUAL、RANDOM", example = "MANUAL") String generateType,
            @Schema(description = "选中的题目列表") List<PaperQuestionItem> questions,
            @Schema(description = "创建人 ID", example = "1") Long createdBy
    ) {
    }

    public record PaperQuestionItem(
            @Schema(description = "题目 ID", example = "1") Long id,
            @Schema(description = "题目分值", example = "5") BigDecimal questionScore,
            @Schema(description = "排序", example = "1") Integer sortOrder
    ) {
    }
}
