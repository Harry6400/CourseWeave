# 评估专家组教师端

评估模块已随 [main](https://github.com/Harry6400/CourseWeave/tree/main) 提供。请从最新的 `origin/main` 新建 `assessment/` 功能分支，按[联合版启动步骤](../../docs/教师端分工.md#启动联合版)操作，无需再解压模块包。

| 功能 | 前端入口 | 后端入口 |
|---|---|---|
| 任务和提交 | [任务中心](views/teacher/TeacherTasksView.vue)、[提交与批改](views/teacher/TeacherTaskSubmissionsView.vue) | [TaskController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/TaskController.java) |
| 题库和组卷 | [题库](views/teacher/TeacherExamsView.vue)、[组卷](views/teacher/TeacherPaperComposeView.vue)、[自动组卷](views/teacher/TeacherAutoPaperComposeView.vue) | [QuestionController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/QuestionController.java)、[ExamPaperController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/ExamPaperController.java) |
| 成绩分析 | [成绩](views/teacher/TeacherGradesView.vue) | [TeacherGradeController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/TeacherGradeController.java) |
| 互动答疑 | [答疑](views/teacher/TeacherQaView.vue)、[会议](views/teacher/TeacherQaMeetingView.vue) | [QaController](../../backend/src/assessment/java/com/smartcourse/backend/assessment/controller/QaController.java)、[WebSocket](../../backend/src/assessment/java/com/smartcourse/backend/assessment/websocket/) |

以上模块来自协作组提供的旧工程，已拆出独立的页面、接口、模型工作流、测试与构建配置。评估工作流未配置密钥。题库仍有[本地示例知识点](stores/knowledgeHub.ts)，不能把示例编号用于任务发布。开发时只修改本目录与 [评估后端](../../backend/src/assessment/)。从仓库根目录运行 `node scripts/check-scope.mjs assessment` 和 `node scripts/check-scope.mjs imports`。

## 任务保存与发布

教师从[教学公共出口](../src/teaching/public.ts)读取本课图谱。选中已确认的知识点后，任务页先逐班调用 `POST /api/knowledge/v1/references/validate`。[任务保存服务](../../backend/src/assessment/java/com/smartcourse/backend/assessment/service/TaskPublication.java)在写入事务中再次调用教学组的[引用服务](../../backend/src/main/java/com/smartcourse/backend/teaching/reference/ReferenceService.java)，按登录教师核对课程、开放班级、图谱版本和节点。任务和引用快照一起提交或回滚，成功后可按 `referenceId` 回查发布时的内容。

例如，教师在课程 7 的图谱第 12 版选中节点 11 和 12，向本课 8 班发布作业时，可向 `POST /api/tasks` 提交以下 JSON。编号和版本均须为整数，请替换成实际读取值。

```json
{"classId":8,"courseId":7,"graphVersion":12,"knowledgeNodeIds":[11,12],"status":"PUBLISHED","taskTitle":"两表关联练习","taskType":"HOMEWORK","submitMethod":"TEXT","totalScore":10}
```

- `DRAFT` 可暂时缺少知识点。通过 `PUT /api/tasks/{id}` 将草稿改为 `PUBLISHED` 时须有 1 到 100 个本课已确认知识点。只传状态也会复核已存选择。旧任务缺少课程或版本时，须重新选点，系统不会自动认领同号节点或改写历史状态。
- 修改已发布任务时，省略知识点会复核原选择，空数组会被拒绝。检查 HTTP 状态和 JSON 的 `code`。格式或必填项错误为 400，图谱过期或班级关闭为 409，跨课、未确认或已删除节点为 422。失败后保留原任务，重新读取图谱再核对。多班发布逐班保存，部分成功后只重试失败的班级。
- 查询任务列表、详情和提交记录不会发布任务、补交或记分。只有显式操作才写入，草稿、已关闭和已发布成绩的任务禁止提交和批改。参见[后端回归测试](../../backend/src/assessment/test/com/smartcourse/backend/assessment/TaskPublicationTest.java)和[前端选点测试](tests/taskKnowledge.test.ts)。
