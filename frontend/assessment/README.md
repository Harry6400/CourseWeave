# 评估专家组教师端

评估模块已随 [main](https://github.com/Harry6400/CourseWeave/tree/main) 提供。请从最新的 `origin/main` 新建 `assessment/` 功能分支，按[联合版启动步骤](../../docs/教师端分工.md#启动联合版)操作，无需再解压模块包。

| 功能 | 前端入口 | 后端入口 |
|---|---|---|
| 任务和提交 | [任务中心](views/teacher/TeacherTasksView.vue)、[提交与批改](views/teacher/TeacherTaskSubmissionsView.vue) | [TaskController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/TaskController.java) |
| 题库和组卷 | [题库](views/teacher/TeacherExamsView.vue)、[组卷](views/teacher/TeacherPaperComposeView.vue)、[自动组卷](views/teacher/TeacherAutoPaperComposeView.vue) | [QuestionController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/QuestionController.java)、[ExamPaperController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/ExamPaperController.java) |
| 成绩分析 | [成绩](views/teacher/TeacherGradesView.vue) | [TeacherGradeController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/TeacherGradeController.java) |
| 互动答疑 | [答疑](views/teacher/TeacherQaView.vue)、[会议](views/teacher/TeacherQaMeetingView.vue) | [QaController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/QaController.java)、[WebSocket](../../backend/src/assessment/java/com/smartcourse/backend/assessment/websocket/) |

以上模块来自协作组提供的旧工程，已拆出独立的页面、接口、模型工作流、测试与构建配置。评估工作流未配置密钥。演示用知识点仍在 [knowledgeHub.ts](stores/knowledgeHub.ts)，接入正式教学图谱前要核对课程和知识点 ID。开发时只修改本目录与 [评估后端](../../backend/src/assessment/)。从仓库根目录运行 `node scripts/check-scope.mjs assessment` 和 `node scripts/check-scope.mjs imports`。
