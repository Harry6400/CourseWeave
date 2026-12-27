# 教学端联调接口

## 交付版入口

教师在「备课审阅」连接本机助手。单课授权只用于 `/api/knowledge/v1/assistant/agent` 的课程摘要、送审和本人连接的回执。教师确认、退回、历史版、交接、教学观察使用单独的教师登录。只发草稿和经过版本检查的交接包，正式发布由任务中心负责。字段、示例和重放规则见[备课审阅文档](../../../../backend/src/main/java/com/smartcourse/backend/teaching/assistant/README.md)。

课程安排使用 `/api/classes/v1/schedule` 与其 `preview`、`apply` 子路径。课次变更不发通知。版本化资料标准同源预览先 POST `/api/resources/v1/editions/{id}/content/preview`，随后会话内 GET `/preview/{slot}/pages/{page}` 可读 PDF 单页，页码从 1 开始，空白页不跳号。若无单页预览或使用跨源 Blob，保留整本阅读器。关闭对话框时释放会话。

以下接口适用于教学版和联合版，支持空图导入、选择追加和本地查找原文。模型默认关闭，演示使用合成数据。教师端接入前先从当前服务登录，使用返回的 Bearer 令牌。演示身份与静态文件均限本机使用。独立 CLI 默认连接演示服务，开发时将 `WENSHU_BASE_URL` 指向当前后端，按需用 `WENSHU_WEB_PORT` 指定对应的前端端口。

## 课程与教学班

1. 教师调用 `GET /api/classes?page=1&pageSize=50`。读取 `data.records` 和 `data.total`，跨页时按班级 id 去重。假设一班、二班的 id 为 7、8，两个记录的 courseId 均为 7。
2. 用 `GET /api/classes/7` 读目录，`GET /api/knowledge/graph?courseId=7` 读图谱。教师按课读取，学生端请使用各自身份和已约定的学生端接口。当前规则按同一教师、同名课程下最早创建的非导入教学班确定 courseId。它不是独立课程表的主键。
3. 目录条目用 knowledgeNodeIds 关联图谱。旧 knowledgePoints 文本只供核对。主归属由节点的 catalogNodeId 表示，额外章节可引用同一点。解除节点主归属向节点更新接口传 catalogNodeId 为 0，删除章节前先核实引用。

## 工作台与跨课程名单

- 教学组工作台调用 `GET /api/knowledge/v1/overview`，当前课仍然只统计 Python 课程，响应增加可选的 `hasOtherCourses`。有其他课程的老师可以切换到全部课程。只有其他课程时直接显示总览。旧客户端可忽略这个字段。
- 工作台切换到全部课程时调用 `GET /api/knowledge/v1/overview/all`。例如返回的 `data` 为 `{"rooms":[{"id":7,"courseId":7,"courseName":"数据分析","className":"一班","studentCount":3}],"studentCount":3,"nodeCount":5,"resourceCount":0,"recent":[]}`。按老师本人范围查询，每个学生、课程图谱只计一次，不含已删除记录。最近资料按时间和 ID 倒序取六条，不返回文件内容。早期服务没有概览接口时才分页取数。
- 名单页面、导出和导入使用 `GET /api/teacher/students`、`GET /api/teacher/students/export` 和 multipart `POST /api/teacher/students/import`。传 `allCourses=true` 查看或匹配教师本人的所有课程，指定 `classId` 时以班级为准。省略这两个字段时优先选 Python 课程，没有 Python 课程时列出全部。按班名导入只匹配范围内唯一且开放的班级。

## 任务关联预检

课程组提供校验，联合版任务页通过[教学公共出口](../public.ts)逐班请求 `POST /api/knowledge/v1/references/validate`。以教师身份传入当前图谱版本和选点，例如 `{"courseId":7,"classId":8,"graphVersion":12,"knowledgeNodeIds":[11,12]}`。返回的 `data` 包含课程、班级、版本和核对后的 `nodes`。预检通过不保证提交时图谱仍然有效。

发布或修改已发布任务时，评估组后端通过 [TaskKnowledge](../../../../backend/src/main/java/com/smartcourse/backend/common/TaskKnowledge.java) 调用教学引用服务，在同一事务内锁定课程、复查版本、保存引用快照。按 `GET /api/knowledge/v1/references/{referenceId}?courseId=7` 可回查发布时选点。快照保留当时内容，不保证原始节点以后不会变更或删除。详见[任务保存与发布](../../../assessment/README.md#任务保存与发布)。

旧接口 `POST /api/knowledge/validate-task` 仍接受不带版本的 JSON，供已有调用方预检。

```json
{"courseId":7,"classId":8,"knowledgeNodeIds":[11,12,11]}
```

成功响应示例

```json
{"code":200,"message":"success","data":{"courseId":7,"classId":8,"knowledgeNodeIds":[11,12]}}
```

- 核对登录教师、课程、教学班和至少一个已确认的本课程知识点。空选择、跨课、未确认和已删除的节点均失败。不能只提交名称。调用方同时检查 HTTP 状态和响应 code，失败保留原草稿并显示 message。
- 两个预检接口都不写任务或预留节点。旧预检结果不能代替发布时需要的图谱版本。
- 不能把此接口当作学生作答记录或成绩来源。学生没有回应时保持未知。

## 资料核对

| 接口 | 输入与结果 |
|---|---|
| `GET /api/resources` | 教师可按 courseId、classId、catalogNodeId、resourceType、keyword、page 和 pageSize 筛选。学生用本人身份和班级，不传教师的 courseId。每页 1 至 1000，按资源 ID 倒序 |
| `POST /api/resources/mentions` | multipart 的 courseId、file。本机查已确认节点名，返回 nodeId、name、location、quote、fragmentCount。最后一项是命中片段数。文件不入库，不调用外部模型 |
| `POST /api/resources` | multipart 的 classId、uploaderId、resourceTitle、resourceType。文件用 file，LINK 用 linkUrl。可重复传 knowledgeNodeIds，可传 catalogNodeId、durationSeconds、downloadEnabled。兼容旧 uploaderId 参数，归属取登录身份 |
| `PUT /api/resources/{id}` | 旧班级文件元信息更新。省略目录字段保留原值，传 0 解除目录归属。省略 knowledgeNodeIds 保留原值，空数组解除所有知识点。版本资料走版本接口，直接更新返回 409 |
| `POST /api/resources/{id}/reuse` | 传 JSON，如 `{"targetClassId":8,"knowledgeNodeId":11,"updatedAt":"2026-12-01T08:30:00"}`。时间取来源记录的原值。只允许本人同课不同班、可读本地文件，目标班须开放。沿用目录与所有已确认关联，返回新的资源 ID。重复或来源变化时重读，不重复提交 |
| `GET /api/resources/{id}/tracking` | 教师取视频资料记录，coverageAvailable 为真时可展示 averageCompletionRate。分母是有有效播放区间的人数和已知时长。单人区间去重，不按班级人数计算，不代表掌握率 |

查找原文支持文字 PDF、PPTX、DOCX 和 UTF-8 编码的 TXT、MD、PY、CSV。上限 20 MB、PDF 150 页、提取内容含标记 240000 字符。图片、扫描件及视频可人工关联。材料中出现一个术语，只能说明该处值得核对。带资源编号的 `POST /api/ai/knowledge-extract` 可按课程重新匹配已保存的资料。结果由教师复核。

### 班级文件与版本资料

教学端资料库、课程目录和备课工具共用课程组的资料接口。新增文件默认使用版本接口。旧链接和单班文件仍可通过原接口读取。课程目录只对没有版本记录的本地文件开放跨班复制，版本资料通过编辑发布范围共享。

- 教师请求 `GET /api/resources?courseId=7&page=1&pageSize=200`，按 `total` 读全各页。另用 `GET /api/resources/v1/editions?courseId=7` 按资源 ID 合并可见范围。旧班级文件按自身 `classId` 归属。版本资料存储在课程首班，不能根据这个班号推断谁能查看。例子 `{"id":42,"revision":2,"version":3,"audience":",8,","draft":false}` 仅对开放的 8 班发布。星号表示本课全部开放班，`DRAFT` 仅教师可见。学生列表在数据库分页前校验在班状态和发布范围。
- 教师以 multipart 向 `POST /api/resources/v1/editions` 提交 `courseId`、`file`、`resourceTitle`、`resourceType`。新增资料时显式提交 `draft=true` 保存草稿，发布到指定班时用 `draft=false` 并重复传入 `audience` 班号。新资料不传范围会发布至全部开放班，前端应区分空选择和明确选择全部。替换已保存文件须核对 `previousId`、`previousVersion` 与 `seriesVersion`。保存新版草稿不会影响原班的资料和引文。另存新资料不传前版参数。
- 教师通过 `PUT /api/resources/v1/editions/42?courseId=7` 更新元信息和发布范围，例如 `{"version":3,"seriesVersion":"本次读取值","metadata":{"resourceTitle":"数据清洗","catalogNodeId":5,"knowledgeNodeIds":[11]},"draft":false,"audience":[8]}`。版本冲突时重新读取资料，不自动重试覆盖。
- 同一 `seriesId` 可有多个班分别采用不同版本。先筛 `active=true` 并排除草稿，再校验班级范围。`previousId` 表示原稿来源。其他班换版后，本班确认引文仍使用 `citationVersion`。若 `futureClasses=true` 且范围是具体班号，沿用原范围时传 `keepScope=true` 并省略 `audience`，继续服务以后新开的班级。
- 教师选中 `restorable=true` 的原版 41 并核对后，通过 `POST /api/resources/v1/editions/41/adopt?courseId=7` 提交 `{"seriesVersion":"本次读取值","classIds":[8]}`。按返回值复核该班的采用版。此操作不能发布草稿。多版共存时写入必须带最新的系列校验值。其他班实际使用的版本不变。
- `GET /api/resources/v1/editions/42/content?download=true` 逐次校验身份、原件状态、班级和下载权限。预览会话读取时也会重新校验。旧 `/uploads/` 静态链接不享有此保护，禁用下载按钮或撤回发布无法撤销他人已持有的公开链接。

## 图谱增量与编辑

教师端 Python 图谱与课程资源关系图都通过课程组接口读写。先用 `GET /api/knowledge/graph?courseId=7` 核对返回的 `courseId`、`graphVersion`、`nodes` 和 `edges`。新客户端创建、编辑、删除时在请求参数带上读到的版本，如 `expectedVersion=9`。版本冲突时先刷新再核对。旧客户端可省略版本，但成功写入同样推进图谱版本。

- `POST /api/knowledge/edges` 新建关系，`PUT /api/knowledge/edges/{edgeId}` 保留关系 ID 并允许更换端点。例如 `{"sourceNodeId":11,"targetNodeId":12,"relationType":"PREREQUISITE"}`。前置边从先学的点指向后学的点，RELATED 对称，EXPLAINS 表示解释，APPLIES_TO 表示应用。手工编辑和导入均检查重复和循环。
- CONTAINS 从父指向子。关系编辑传 `syncHierarchy=true` 会同时调整上级和分支层级，省略版本的旧客户端默认采用该行为。带版本且省略此参数时可以单独建立概念包含关系，保留原上级。要调整主归属，请编辑节点的 `parentId` 或明确选择同步层级。旧视图按第一层展示根节点，Python 图谱保留从零开始的单元层级。
- `POST /api/ai/knowledge-graph-draft` 传 multipart 的 `courseId`、`file`，可加 `guidance`。使用外部模型前先核实材料授权。传 `append=true` 时仅追加新节点，预览会为占用的编码分配新编码，列出不能选择的同名项 `conflicts`。传 `append=false` 时仅允许空图。省略此参数时允许核对后复用唯一、已确认的同名点，返回 `reused` 和 `existingEdgeIndexes`。预览保留 15 分钟，重启后重新生成。
- `POST /api/ai/knowledge-graph-draft/{id}/confirm?courseId=7` 传 `{"nodeCodes":["K1","K2"]}` 确认追加。未选父级时子点独立导入，仅保留两端均选中的关系。兼容首次空图省略 append 的旧客户端。模型预览不传请求体时按原约定整批确认。选择为空、冲突或预览失效均不写入。独立追加允许在课程锁内重新核对候选名称与编码，不能通过此路径挂接到既有节点。
- `POST /api/ai/knowledge-graph-draft/local` 用于 Python 课程本地提取，不会发送给外部模型。此预览必须通过 `POST /api/ai/knowledge-graph-draft/{id}/confirm-selection?courseId=7` 逐项核对，如 `{"nodeCodes":["K1","K2"],"edgeIndexes":[0]}`。序号从零开始，来自预览原始边列表。保留子节点时须保留相应上级和主包含关系。此路径及同名点复用均要求图谱版本与预览时一致。
- `GET /api/ai/results/{id}` 校验登录教师和实际班级，传入课程 ID 时一并核对班级归属。版本资料的结果还须核实上传者、目标资料和当前版本，不允许通过旧结果入口绕过。
- 验收时至少检查两班同课、同名跨课、无效班级、软删除、重复复用、预览过期以及重启后仍能按正式 ID 查回结果。测试入口为 ResourceWorkflowTest、KnowledgeGraphTest、RosterIntegrityTest、TeachingMediaAccessTest。
