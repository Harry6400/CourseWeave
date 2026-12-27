# 教学资料的版本、可见范围和原件

教师可先上传草稿，核对来源页、代码行或字幕时间，再开放给指定教学班。正式发布任务前仍要核验资料版本与目标班级。班级成员、资料版本或可见范围变化时应重新读取，不能把旧链接当作授权。

## 接入约定

提供方为 teaching，调用方为教师资源页、备课附件选择器和后续学生端资料预览。新客户端使用 `/api/resources/v1/editions`，沿用开发版 Authorization。列表、元数据和预览句柄返回 ApiResponse，原件读取返回二进制流和实际 HTTP 状态。

| 请求 | 行为 |
|---|---|
| POST /api/resources/v1/editions | multipart 字段 courseId、resourceTitle、resourceType、file。可选 draft、audience、downloadEnabled、catalogNodeId、knowledgeNodeIds、analyze、transcribe。换版带 previousId、previousVersion 和 seriesVersion |
| GET /api/resources/v1/editions?courseId=7 | 教师读取所有版本及各班采用状态，按 seriesId 分组 |
| GET /api/resources/v1/editions/{id}?courseId=7 | 读取 revision、version、previousId、audience、hits、confirmed、purpose 与 changes |
| POST /api/resources/v1/editions/{id}/confirm?courseId=7 | 复核该版本的候选位置和用途。例如 `{"version":2,"positions":[0],"purpose":"课堂示范"}` |
| PUT /api/resources/v1/editions/{id}?courseId=7 | 编辑该版元数据和可见范围，带 version 和 seriesVersion，冲突时重读 |
| POST /api/resources/v1/editions/{id}/adopt?courseId=7 | 教师确认后让指定班采用已发布过的受控版本，返回同系列各版的最新状态 |
| GET /api/resources/v1/editions/{id}/content | 鉴权后原件预览，支持单段 Range。显式传 download=true 时检查下载开关，返回附件 |
| POST /api/resources/v1/editions/{id}/content/preview | 同源播放器或 PDF 查看器申请临时预览，取 data.id 为 slot |
| GET 或 DELETE /api/resources/v1/editions/{id}/content/preview/{slot} | 浏览器附带原会话。GET 按版本和当前权限读取，DELETE 释放句柄。使用结束应释放 |

例如，教师为课程 7 的两个班备课。第一次上传带 `draft=true`，资料仅留在草稿。核对后传 `draft=false` 和 `audience=92` 只开放给 92 班。多班可重复传 audience。明确开放时省略 audience 表示全课程，空列表不合法。旧客户端换版同时省略 draft 和 audience 时保留原范围，未明确发布的草稿继续保留。个人代号、私有追问和复测记录不应写入公开附件。

## 同一资料按班换版

假设课程 7 的 01 班和 02 班分别是 7 和 8，两个班都在使用资料 41 的 V1。上午 01 班已经完成练习，下午要给 02 班换一个例子。

1. 教师打开「教学资源」，查看 V1 的详情，选择「编辑」并放入新文件。选中 02 班后，「发布后的班级变化」显示 01 班保留 V1、02 班将采用 V2。选「保存新版草稿」只保存教师稿，两个班仍用 V1。上传接口传原版的 `previousId=41`、`previousVersion`、`seriesVersion` 和 `draft=true`，不传班级。
2. 核对候选出处、原件和教案。原来已确认的引文保留在原文件，新文件仅给出匹配建议。直接发布新版也会按实际选班更新，选「另存为独立资源」则创建新的资料系列。
3. 若 V2 编号为 42，从草稿「发布」重新选择 02 班。先重新读版本列表，再向 `PUT /api/resources/v1/editions/42?courseId=7` 发送 `{"version":0,"seriesVersion":"本次读取值","metadata":{"resourceTitle":"一对多退款例题","catalogNodeId":5,"knowledgeNodeIds":[11]},"draft":false,"audience":[8]}`。例中的目录和知识点必须属于本课。原 02 班的 V1 预览失效，01 班已有的 V1 预览及确认引文继续可用。
4. 要恢复 02 班的旧例，打开同系列任一在用资料的详情，在「各班采用的版本」里为 02 班选择「改用其他版」，查看 V1 原件和引文，确认后才切换。请求为 `POST /api/resources/v1/editions/41/adopt?courseId=7`，请求体为 `{"seriesVersion":"本次读取值","classIds":[8]}`。返回同系列的新状态。需复核目标版处于活动状态且该班在范围内。草稿、教师主动删除的原件、缺失的原件及失效的目录或知识点不能通过此操作恢复。
5. 若只想暂停共享，可在对应版本详情选择「撤回为草稿」。此操作会撤回这一个版本对所有采用班的开放，其他版本继续服务原班。需要只切换一个班时使用上一步。

### 读写版本和可见范围

- `seriesId` 标识资料系列。`previousId` 记录这次基于哪份原稿换版，可能存在多个分支。`revision` 是系列内的文件版次，不能据此推断各班的采用版。先筛出 `active=true` 且非草稿的版本，再按 `audience` 和开放班级求交集。历史状态仍包含原范围，不能仅凭它授予访问。
- `version` 校验该版编辑。`seriesVersion` 校验整个系列及班级状态，换版、发布、修改范围和回切均传最近读到的值。旧客户端仅在系列尚只有一份时可省略。冲突时返回业务码 409，保留教师输入，重新读取后再由教师判断。不得用最新值自动重放旧操作。
- `citationVersion` 对应确认引文。把其他班切出当前版本不会使本班的原引文失效。定位时用 `GET /api/resources/v1/editions/{id}/citation`，传 `courseId`、`classId`、`graphVersion`、`nodeId`、`revision` 和 `version`，这里的 `version` 取 `citationVersion`。每次都核验当前班级、版本和引文。备课页可选「回看旧版原文」核对已失效的本班出处。教师历史入口单独读取版本详情并核对原有版次、片段、知识点和引文，只供回看。核对本班原文失败时不会自动改走教师历史。
- 全班版 `audience="*"` 继续覆盖以后新开的教学班。只给 02 班换版后，V1 的范围按当前其余班号返回，例如 `",7,"`，并带 `futureClasses=true`。若当前班都单独换过版，此范围可为空字符串。新班仍用 V1。保持该默认范围时发送 `keepScope=true` 且不传 `audience`。显式班号只覆盖所列班级。归档班不可访问、不可作为新的采用目标。
- `restorable` 标识可供教师选择的受控已发布版本。服务端仍会复核原件是否在盘。升级前由换版自动退役的记录通过后继版本识别。旧单班文件首次换版保留原班归属。已有静态链接不能通过本功能撤销。

## 文件与会话边界

- 新版本原件由 EditionFiles 管理，默认写入上传目录同级的 `data/teaching-originals/<上传目录名>`，可通过 `teaching.material-private-dir` 配置。备份时同时保存数据库和文件目录，禁止将该目录映射为公共静态路径。既有数据库需核对 teaching_material_edition 表中的 original_key、retired 和 citation_version。后两个字段可空，升级前数据保留空值。默认本地 H2 由 Hibernate 更新结构。
- 预览句柄绑定当前会话、访问者、资料编号与版本。单会话最多 12 个，闲置 15 分钟过期。学生每次读取应满足账号启用、有效在班、开放班级和版本可见条件。仍在使用旧版的班可继续查阅旧版。全班均已切换后，只有任课教师能回看退役原件。失效后关闭旧预览并重新打开。非同源页面按授权读取 Blob，大文件优先使用同源代理。
- TXT、CSV、脚本、Notebook 等按文本预览，PDF、图片和视频使用限选类型。关闭下载按钮不能阻止已获准查看者留存内容。Notebook 提取会忽略输出，但授权读取原文件仍可能看见输出和元数据，上传前先检查并清理。
- 已经放入公共 `/uploads/` 的历史文件没有自动迁移。开发版 `Bearer user-编号` 由公共集成提供，不能用于生产身份验证。上线之前需由公共组升级认证、迁移旧文件、核验静态映射和跨组调用方。本组只用合成资料验收。

实现参考 [Spring MVC 的 Range 请求说明](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-range.html)和 [OWASP 上传文件建议](https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html)。覆盖用例见 EditionContentHttpTest、LessonLibraryTest、GroundedPromptsTest、TeachingStudioHttpTest，以及前端 resourcePublication、resourcePath 和 resourcePathView 测试。
