package com.smartcourse.backend.teaching.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class TeachingRequests {

    private TeachingRequests() {
    }

    public record TaskKnowledgeSelection(Long courseId, Long classId, List<Long> knowledgeNodeIds) {}

    public record ReuseRequest(Long targetClassId, Long knowledgeNodeId, LocalDateTime updatedAt) {}

    public record GraphSelection(List<String> nodeCodes) {}

    public record VideoEvent(Long studentId, Integer playStartSecond, Integer playEndSecond,
                             Integer watchedSeconds, String actionType, String clientSessionId) {}

    public record VideoEdit(String title, String description, String chapterTitle, Integer durationSeconds, Integer sortOrder) {}

    public record CreateClassRequest(
            @Schema(description = "兼容旧客户端的字段，归属由当前登录教师确定", example = "1") Long teacherId,
            @Schema(description = "班级名称", example = "Python 智慧课程 1 班") String className,
            @Schema(description = "学期", example = "2026 春季") String semester,
            @Schema(description = "课程名称", example = "Python 程序设计") String courseName,
            @Schema(description = "课程编号", example = "A0806151010") String courseCode,
            @Schema(description = "院系", example = "软件工程系") String department,
            @Schema(description = "学分", example = "3") Integer credit,
            @Schema(description = "学时", example = "48") Integer hours,
            @Schema(description = "考核方式", example = "考查") String examType,
            @Schema(description = "授课教师", example = "王老师") String teacher,
            @Schema(description = "先修课程", example = "程序设计基础") String prerequisite,
            @Schema(description = "教材", example = "Python编程与数据分析基础") String textbook,
            @Schema(description = "课程简介", example = "本课程介绍 Python 基础语法") String courseDescription,
            @Schema(description = "课程封面地址") String coverUrl,
            @Schema(description = "开始日期", example = "2026-03-01") LocalDate startDate,
            @Schema(description = "结束日期", example = "2026-07-01") LocalDate endDate
    ) {
    }

    public record AddClassStudentRequest(
            @Schema(description = "学生用户 ID，已注册学生可传", example = "2") Long studentId,
            @Schema(description = "基础学生库 ID，未注册学生从基础库加入时传", example = "1") Long foundationStudentId
    ) {
    }

    public record JoinClassRequest(
            @Schema(description = "班级邀请码", example = "A1B2C3") String inviteCode
    ) {
    }

    public record CreateResourceRequest(
            @Schema(description = "班级 ID", example = "1") Long classId,
            @Schema(description = "上传人 ID", example = "1") Long uploaderId,
            @Schema(description = "资源标题", example = "Python 列表基础") String resourceTitle,
            @Schema(description = "资源类型：VIDEO、PDF、PPT、DOC、LINK", example = "VIDEO") String resourceType,
            @Schema(description = "文件访问地址", example = "https://example.com/python-list.mp4") String fileUrl,
            @Schema(description = "文件名", example = "python-list.mp4") String fileName,
            @Schema(description = "文件大小，单位字节", example = "1048576") Long fileSize,
            @Schema(description = "文件 MIME 类型", example = "video/mp4") String mimeType,
            @Schema(description = "视频时长，单位秒", example = "600") Integer durationSeconds,
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds,
            @Schema(description = "是否允许下载", example = "true") Boolean downloadEnabled
    ) {
    }

    public record CreateVideoLogRequest(
            @Schema(description = "资源 ID", example = "1") Long resourceId,
            @Schema(description = "学生用户 ID", example = "2") Long studentId,
            @Schema(description = "播放开始秒数", example = "0") Integer playStartSecond,
            @Schema(description = "播放结束秒数", example = "120") Integer playEndSecond,
            @Schema(description = "本次观看秒数", example = "120") Integer watchedSeconds,
            @Schema(description = "行为类型：PLAY、PAUSE、SEEK、END", example = "PLAY") String actionType,
            @Schema(description = "客户端会话 ID", example = "session-001") String clientSessionId
    ) {
    }

    public record CreateKnowledgeNodeRequest(
            @Schema(description = "所属课程 ID", example = "1") Long courseId,
            @Schema(description = "所属课程目录节点 ID") Long catalogNodeId,
            @Schema(description = "知识点名称", example = "列表") String nodeName,
            @Schema(description = "知识点编码", example = "PY-LIST") String nodeCode,
            @Schema(description = "知识点描述") String description,
            @Schema(description = "难度：入门、基础、进阶、综合", example = "基础") String difficulty,
            @Schema(description = "层级", example = "1") Integer level,
            @Schema(description = "父知识点 ID") Long parentId
    ) {
    }

    public record CreateKnowledgeEdgeRequest(
            @Schema(description = "起始知识点 ID", example = "1") Long sourceNodeId,
            @Schema(description = "目标知识点 ID", example = "2") Long targetNodeId,
            @Schema(description = "关系类型：PREREQUISITE、RELATED、CONTAINS", example = "PREREQUISITE") String relationType,
            @Schema(description = "关系权重", example = "1") BigDecimal weight
    ) {
    }

    public record KnowledgeExtractRequest(
            @Schema(description = "资源 ID", example = "1") Long resourceId
    ) {
    }

    public record UpdateTeacherStudentRequest(
            @Schema(description = "姓名") String name,
            @Schema(description = "邮箱") String email,
            @Schema(description = "学校") String school,
            @Schema(description = "学院") String college,
            @Schema(description = "专业") String major
    ) {
    }

    public record CreateTeacherStudentRequest(
            @Schema(description = "姓名", example = "张三") String name,
            @Schema(description = "学号", example = "20240001") String studentNo,
            @Schema(description = "邮箱", example = "student@example.com") String email,
            @Schema(description = "学校", example = "东北大学") String school,
            @Schema(description = "学院", example = "软件学院") String college,
            @Schema(description = "专业", example = "软件工程") String major,
            @Schema(description = "教师本人可管理的目标班级 ID") Long classId,
            @Schema(description = "可选，仅新建账号可用。省略时由学生注册激活") String password
    ) {
    }

    public record UpdateClassRequest(
            @Schema(description = "班级名称") String className,
            @Schema(description = "学期") String semester,
            @Schema(description = "课程名称") String courseName,
            @Schema(description = "课程编号") String courseCode,
            @Schema(description = "院系") String department,
            @Schema(description = "学分") Integer credit,
            @Schema(description = "学时") Integer hours,
            @Schema(description = "考核方式") String examType,
            @Schema(description = "授课教师") String teacher,
            @Schema(description = "先修课程") String prerequisite,
            @Schema(description = "教材") String textbook,
            @Schema(description = "课程简介") String courseDescription,
            @Schema(description = "课程封面地址") String coverUrl,
            @Schema(description = "课程目录节点") List<Map<String, Object>> catalogNodes,
            @Schema(description = "开始日期") LocalDate startDate,
            @Schema(description = "结束日期") LocalDate endDate
    ) {
    }

    public record UpdateResourceRequest(
            @Schema(description = "资源标题") String resourceTitle,
            @Schema(description = "资源类型") String resourceType,
            @Schema(description = "目录 ID，省略保留原值，传 0 解除目录关联，所属班不变") Long catalogNodeId,
            @Schema(description = "文件访问地址") String fileUrl,
            @Schema(description = "文件名") String fileName,
            @Schema(description = "文件大小") Long fileSize,
            @Schema(description = "文件 MIME 类型") String mimeType,
            @Schema(description = "视频时长") Integer durationSeconds,
            @Schema(description = "关联知识点 ID 列表") List<Long> knowledgeNodeIds,
            @Schema(description = "是否允许下载") Boolean downloadEnabled
    ) {
    }

    public record UpdateKnowledgeNodeRequest(
            @Schema(description = "所属课程 ID") Long courseId,
            @Schema(description = "所属课程目录节点 ID，传 0 解除关联") Long catalogNodeId,
            @Schema(description = "知识点名称") String nodeName,
            @Schema(description = "知识点编码") String nodeCode,
            @Schema(description = "描述") String description,
            @Schema(description = "难度") String difficulty,
            @Schema(description = "兼容旧请求，实际层级由父子关系计算") Integer level,
            @Schema(description = "父知识点 ID，传 0 移到根层") Long parentId
    ) {
    }

    public record UpdateKnowledgeEdgeRequest(
            @Schema(description = "关系类型") String relationType,
            @Schema(description = "关系权重") BigDecimal weight,
            @Schema(description = "新起点，省略则不变") Long sourceNodeId,
            @Schema(description = "新终点，省略则不变") Long targetNodeId
    ) {
        public UpdateKnowledgeEdgeRequest(String relationType, BigDecimal weight) {
            this(relationType, weight, null, null);
        }
    }

    public record FileUploadResponse(
            @Schema(description = "文件访问路径", example = "/uploads/2026/06/abc123.jpg") String fileUrl,
            @Schema(description = "原始文件名", example = "avatar.jpg") String fileName,
            @Schema(description = "文件大小（字节）", example = "102400") Long fileSize,
            @Schema(description = "MIME 类型", example = "image/jpeg") String mimeType
    ) {
    }
}
