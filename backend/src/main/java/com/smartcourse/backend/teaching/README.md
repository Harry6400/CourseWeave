# 课程大脑开发与联调

**第 21 组教学交付版，2026 年 12 月 27 日**　[独立 CLI、任务交接与合成回执](assistant/README.md) · [跨设备日程](schedule/README.md) · [分班换版](MATERIALS.md)。T6 包内的入口文档列出从空库重建样章的命令。下方旧工作区、端口和测试结论按当次记录保留。

本轮在线构图以 8 份合成材料复测，已逐条核对 63 条引文。模型的节点拆分、别名和先修判断仍需要教师确认。课堂片段在本机用字幕、无字幕转写和无关语音对照，另经 Edge 核对时间跳转及 PDF 原页。具体材料、指标口径和限制见随包复测记录。教师端可交接五类任务，正式发布、学生作答和评估结果仍由各子系统负责。

**接手请先读 [文枢会话交接](HANDOFF.md)**，其中有当前工作区、分工约束、实站端口、两班核验结果和待联调事项。下文保留各功能交付时的记录。

[完整开发计划、调研依据和 14 项新增需求](DEVELOPMENT_PLAN.md)　·　[智能备课、引文检索与复测建议](AI_EVOLUTION.md)

[动态知识图谱与复测联动](TEACHING_NETWORK.md)　·　[知识图谱、课堂推演与接口验收](GRAPH_GUIDE.md)　·　[十四个教师场景与验证方法](TEACHER_SCENARIOS.md)　·　[两班演示与合成材料](demo/DEMO.md)　·　[教学设计交接接口](#教学设计交接接口)　·　[验证结果](#本轮验证结果)

[一节课的完整流程](TEACHING_FLOW.md)　·　[班级证据与回讲](MAP_INSIGHTS.md)　·　[Python 推演](PYTHON_LAB.md)　·　[教案库](LESSON_LIBRARY.md)　·　[差异化备课](DIFFERENTIATION.md)　·　[版本化资料与原件](MATERIALS.md)

## 本机打开方式

在仓库根目录打开两个 PowerShell 窗口。若刚检出代码，先按[根目录启动说明](../../../../../../../../README.md)准备依赖。本机已有依赖和打包结果时可直接执行下列命令。

```powershell
# 后端窗口
Set-Location backend
mvn -B -ntp "-Dteacher.output=target/teaching-package" package
java -jar target/teaching-package/backend-0.0.1-SNAPSHOT.jar
```

```powershell
# 前端窗口
Set-Location frontend
npm.cmd run dev
```

从 [教师工作台](http://127.0.0.1:5173/teacher) 登录后进入“教学设计”。默认教学版使用本机 H2 和本地上传目录。若只需演示页面交互，可使用[合成数据预览](#本轮验证结果)。仅用于本机开发。

## 本轮交付范围

教师从现有工作台或菜单进入“教学设计”，路径 `/teacher/studio`。使用教学版已有登录与布局。先建《Python编程与数据分析基础》、至少一个开放教学班、至少一个已确认知识点。教学设计按班保存，可以导出教师备份。跨组交接仍需由三组确定正式发布服务与接收方。

| 计划 | 可操作的教师流程 | 仍需验证或接入 |
|---|---|---|
| A1 至 A2 | 按教师归并 Python 课程、多班共享目录与图谱、班级独立备课和资料可见范围。新增课程只接受指定名称，保留历史数据 | 数字课程入口仍是最早班级的 ID。课程标识按教师确定，尚未迁移到独立课程表。仅规范化空白和大小写，不猜测旧名映射 |
| B1 至 B3 | 目录预览并追加未发布章节，图谱按原文核对、增量复用、编辑关系、版本检查及历史引用。教师可手工完成 | 模型测试使用替身和真实解析器。未验证在线模型质量、扫描件 OCR、多机预览和长调用恢复 |
| C1 至 C2 | 正文和字幕按节点名、Python 语法和操作术语推荐，优先展示实际代码和讲解。教师复核位置与用途，支持旧版回看、撤销、换版差异提示 | 每点按证据强弱保留最多四个不同片段。用途按该版勾选的片段统一设置。转写依赖本地模型。未验证实际语音、视频解码和跨浏览器 PDF 跳页 |
| D1 至 D3 | 五种任务设计、章节与难度建议、附件预检、学生视角预览、双表反例、教师交接 JSON 与历史知识点引用 | 组卷建议按节点列出题型和数量。任务发布、真实试题、评分和批改由后续联调提供。本组不执行不受信任的 Python 代码 |
| E1 至 E4 | 教师记录预测、进度和观察证据。可对照同一作业，追加复测，导出匿名问卷，核对资料覆盖，记录课程更新，选择记忆时长 | 教师汇总或粘贴匿名投票，问卷和证据由教师核实录入。未接入学生实时事件或评估成绩。缺少证据不会触发能力或诚信结论 |
| F1 | 提供 HTTP 联调测试、组件交互测试、独立压力测试、演示数据与接口文档 | 尚未通过学生端、联合模式、真实教师访谈、生产数据库或课堂现场验收 |
| N01 至 N14 | 口试、分级提示、迁移题对、覆盖矩阵、错因分组、同伴轮换、独立复测、数字助教、材料预检、说法核对、图谱实验和课堂复盘均有教师入口 | 使用规则、模板、教师确认和可选模型。数字助教为原创图形与逐行讲稿。各场景的课堂有效性仍需教师试用，未实现真人视频合成或克隆 |

## 架构决策

保留 Spring Boot 模块化单体、Vue 教师端和现有两种构建。按业务能力组织新增代码，读写逻辑分离，共用事务数据库。课程图谱写入需要一次性完成归属校验、版本检查和多表变更。在当前单课多班规模，进程内调用和本地事务足以表达这些约束。暂不引入网关、分布式事务、消息中间件或独立读库。

```mermaid
flowchart LR
  V[教学页面] --> A[教学 API 客户端]
  A --> C[教师端 HTTP 控制器]
  C --> Q[GraphQueries 查询]
  C --> U[NodeUsageQuery 按点查教学使用情况]
  C --> P[PythonMap 空课模板]
  C --> PA[PythonAdditionService 已有图谱增补]
  C --> J[GraphDraftJobs 模型预检与分批提取]
  J --> M
  C --> X[PythonExtractor 本地代码分析]
  X --> I
  C --> W[GraphCommands 编辑]
  C --> R[ReferenceService 引用]
  C --> S[StudioService 班级备课与交接]
  S --> R
  S --> E[EditionService 批量核对附件]
  C --> L[LearningEvidence 只读证据汇总]
  L --> S
  L --> R
  C --> M[MaterialJobs 材料处理限流]
  M --> T[GraphTrial 提取对照]
  T --> AI[模型适配器]
  M --> I[GraphImportService 预览与确认]
  M --> D[目录草稿]
  I --> AI[模型适配器]
  D --> AI
  I --> G[GraphRevisions 课程版本]
  W --> G
  Q --> G
  R --> G
  P --> G
  PA --> G
  G --> DB[课程归属与持久化]
```

- **新增业务**在 teaching 下建立业务包，控制器只负责协议转换，输入放在 dto，规则尽量能单独测试，新增表用 teaching_ 前缀。前端沿用本组 api、components、views 和 routes.ts。不要复制别组源码，禁止把业务加进公共登录、路由装配或共享实体。
- **并发写**先锁课程对应的首班记录，再读版本、校验及写入，异常一并回滚。确认引用需要锁目标班时按 ID 递增获取。不同课程之间没有应用级全局写锁。旧图谱从 V0 开始，手工编辑和整批 AI 导入按事务推进版本。版本只在本课程内比较，不能作为全局时间戳。所有新写入必须经过这一入口。
- **读路径**图谱按本课有效端点查边，读取图谱与校验使用只读事务。核验仅查选中的节点，历史列表按游标取摘要，点开才取引文。前端预建先修索引，切换课程时丢弃过期响应。当前仍整图返回，不能据此推断万级节点的浏览器渲染速度。
- **慢操作**材料读取和教学模型请求共用进程内并发上限，默认 4，可由后端配置 `teaching.ai.max-concurrent`。超限返回业务码 429，不自动重试。模型调用在图谱写事务之外，教师确认才持有写锁。新页面用 GraphDraftJobs 支持预检、教师确认发送、进度查询与取消，保留旧同步接口。后台作业与预览保存在单进程内，服务重启会失效。多机扩容前应持久化作业与预览并协调并发名额。只有当 OCR、视频或模型计算需要独立资源、独立发布时，再拆出工作进程。
- **材料链路**新版本原件由 `EditionFiles` 写入非静态目录，`EditionReader` 按访问者和版本核验。保留旧版 `ResourceFiles` 和 `OfficePreview`，复用 `MaterialText` 的物理页序与文本解析。视频统计由无状态的 `VideoTracking` 处理，跳转与重看分开。交接按所选附件批量查询文件和版本，保留教师选择顺序。未授权、已替换和跨课附件不能交接。
- **备课记录**页面加载、冲突提示、备份与恢复由 `useTeachingStudio` 管理。设计、复测、材料预检、教研复盘独立组织。后端 `NotebookSchema` 共用保存和恢复校验。备课与交接按修订号检查，观察汇总走独立的只读事务。班级内共用一个修订号，多人密集协作时宜按设计和课堂场次拆开存储。
- **部署边界**本机 H2、简化身份，仅用合成数据。正式多人环境需公共组统一可信身份、权限和数据库迁移。需在目标数据库上复测课程行锁、索引、连接池与容量。当前按同一教师、相同课程名、首个有效教学班 ID 兼容旧数据，排除导入班。重名课程、改名拆组及多个教师共享课程仍需显式课程主键和班课关系迁移。对外一直区分 courseId 和 classId。

## 教师端知识点引用 v1

调用方为课程组教师页面，后续可由评估组任务发布服务调用。提供方为 teaching。评估组不需要依赖 teaching 内部类。前端公共出口如需新增方法，另提集成 PR。已有公共出口不变。

| 方法与路径 | 用法 |
|---|---|
| GET /api/knowledge/courses | 返回兼容的课程列表，新增 classes，含 id、className、status。课程 id 和目标班 id 分开传 |
| GET /api/knowledge/graph?courseId=7 | 保留 nodes、edges，增加 courseId、graphVersion。只能用首班作为课程入口 |
| POST /api/knowledge/v1/references/validate | 核对当前版本、教师归属、开放班级及全部节点，返回选择内容，不写库 |
| POST /api/knowledge/v1/references | 同一请求体，事务内重验并固化当时选中的知识点，返回 id、createdAt、selection。相同教师及相同内容重试复用一条记录 |
| GET /api/knowledge/v1/references?courseId=7 | 按 id 降序取 20 条摘要，下一页传 before 为上一页最后一个 id |
| GET /api/knowledge/v1/references/73?courseId=7 | 读取教师当时确认的记录，节点改名或删除后仍保留。仅留存当时选中节点的内容，不保存整图或课件原文件 |

以课程 7、二班 9、图谱 V3 为例。两次 POST 均只发标识。示例中的编号需替换为实际返回值。

```json
{"courseId":7,"classId":9,"graphVersion":3,"knowledgeNodeIds":[23,28]}
```

- 使用现有登录请求封装。读取响应体的 code、message、data，成功码为 200。400 为参数错误或选择数量不在 1 到 100 内，401 为未登录，403 为归属错误，409 为旧版本或班级已关闭，422 为包含无效节点。重复 ID 去重后按 ID 排序。只接受本课未删除且 CONFIRMED 的节点。原文缺失时不自动生成来源。
- 节点与关系的写接口新增可选参数 `expectedVersion`，教学页面发送当前版本。旧客户端省略仍可写，无法对这些请求保证旧页面冲突检测。409 后重新获取图谱，由教师核对再操作。创建子节点时由服务端同时创建包含关系。
- **发布集成待办**任务主记录只有一份。发布方必须校验当前课程、班级、版本与至少一个有效知识点，失败保留草稿。存储 referenceId 和版本便于回溯。历史引用不能直接授权新发布。跨进程校验和任务落库之间存在时间差，联调时需约定按已确认版本发布或由公共集成层协调同一事务。
- **学生端待办**由发布方根据真实身份、选课关系、任务发布状态及开放时间决定可见性。学生端只读取授权任务下的知识点名称、允许展示的片段和资源定位。不得透传教师凭据、整图、未发布内容、答案或隐藏用例。任务类型、图谱版本、班级人数分母与学习状态枚举由三组共同冻结。本轮未新增学生接口。
- **首次联调**准备一课两班和另一门对照课。选第二班与正式知识点，校验并确认。重复提交返回同一编号，空选择、跨课和旧版本必须失败。改名、删除后查原引用。后续接入一次任务发布、学生按班读取、提交和批改结果回传。

## 材料与版本接口

以下写接口使用已有教师凭据。教研材料中的提示视为数据。上传前请确认可以使用并删除姓名、学号、密钥及私人对话。模型请求由教师主动发起。

| 接口 | 输入与行为 |
|---|---|
| POST /api/ai/course-catalog-draft | multipart 传 courseId、file，返回目录建议。前端核对后才用原目录接口追加，各条默认未发布 |
| POST /api/ai/knowledge-extract?courseId=7&version=0 | 请求体传 resourceId，仅本课当前资料。重新解析本机文档，视频仅复用已有字幕命中。相同结果复用记录，保留教师已确认的片段。未录入版本的旧资料先通过版本上传原件 |
| GET /api/ai/results/{resultId}?courseId=7 | 校验教师、当前资源和结果类型。resultJson 仅含来源及命中节点、片段序号、视频秒数。原句在对应的资料版本中复核 |
| POST /api/ai/knowledge-graph-draft | 使用 multipart 上传 courseId、file。可附 guidance 指定不超过 500 字的教学侧重。返回 id、draft、reused。唯一同名的已确认节点可复用，编码冲突自动避让，歧义或重复材料返回 409 |
| POST /api/ai/knowledge-graph-draft/{id}/confirm?courseId=7 | 确认教师、课程、版本与服务器预览。预览在本进程保存 15 分钟，最多 64 份，失效要重新生成。确认失败回滚图谱 |
| POST /api/resources/v1/editions | multipart 包含 courseId、resourceTitle、resourceType、file。可选 catalogNodeId、重复的 knowledgeNodeIds、重复的 audience 班级 ID、downloadEnabled、durationSeconds、previousId、analyze、subtitle、transcribe。明确发布时省略 audience 表示课程所有开放班。换版带 previousId、previousVersion、seriesVersion，传 draft=true 可先存为仅教师可见的新版 |
| GET /api/resources/v1/editions?courseId=7 | 仅查元数据。revision 是文件版次，version 是本条记录的并发版本，previousId 指向原稿。按 seriesId 分组，用 active、draft、audience 判断在用班级。futureClasses 表示以后新开班的默认版本 |
| GET /api/resources/v1/editions/{id}?courseId=7 | 返回原文件位置、hits、confirmed、purpose、changes。每个命中含节点、原句、上下文、页段号或视频秒数。版本间按引文与上下文匹配，不自动迁移 |
| POST /api/resources/v1/editions/{id}/confirm?courseId=7 | JSON 传 version、positions、purpose。positions 为 hits 的从零开始的位置数组，清空选择可撤销。版本冲突返回 409 |
| PUT /api/resources/v1/editions/{id}?courseId=7 | 传 version、seriesVersion、draft、audience、metadata，包括标题、类型、目录、知识点和下载开关。不得借此替换文件。新版保留旧版文件和已确认片段 |
| POST /api/resources/v1/editions/{id}/adopt?courseId=7 | 核对当前 seriesVersion 和目标 classIds，确认指定班改用已发布过的受控版本。原引文保留在原版。详见[按班换版及恢复](MATERIALS.md) |

材料支持可提取文本的 PDF、PPTX、DOCX、UTF-8 TXT、MD、PY、CSV。正文分析限制为 20 MB、PDF 150 页、含位置标记共 240000 字符。调用模型时按约 24000 字符分批，最多 16 批。图谱引文必须来自对应片段，单条最多 180 字。物理页码保留，文本使用非空段编号。视频可附 SRT 或 VTT，取每条字幕的起始整秒。未配置转写时可手工指定知识点。

- 直连模型在后端使用 `AI_PROVIDER=direct`、`AI_BASE_URL`、`AI_API_KEY`、`AI_MODEL`。基础地址后会追加 `/chat/completions`。已有 Dify 适配器使用 `AI_PROVIDER=dify`，需另配服务与工作流。模型默认关闭。禁止提交密钥。
- 需要自动转写时，在本机配置 [Whisper 命令](https://github.com/openai/whisper/blob/main/whisper/transcribe.py)、本地模型和 ffmpeg。将 `teaching.whisper.executable` 与 `teaching.whisper.model` 分别指向可执行文件与模型文件的绝对路径。中文转写上限 150 秒，超时改用分段或字幕。视频不会发往第三方语音接口。
- 新版本资料支持草稿、分班可见、带鉴权的原件读取和短时预览。详见[上传、预览与下载契约](MATERIALS.md)。已有公共路径 `/uploads/` 中的历史文件仍需迁移，公共登录凭据仍是开发版。只用合成资料联调。

## 教学设计交接接口

基础路径为 `/api/classes/{courseId}/studio/v1/{classId}`。下表为相对路径。courseId 取课程入口，classId 取目标班。revision 属于该班的备课记录，graphVersion 属于课程图谱，不能互换。首次 revision 为 0，每次写入以后应采用响应中的新值。

| 方法 | 输入和用途 |
|---|---|
| GET 基础路径 | 返回 revision、content、mode、preference、expiresAt。content 为本班备课记录 |
| PUT 基础路径 | 写入 revision 和完整 content。顶层键包括 draft、designs、observations、rounds、timeline、surveys、updates、narration、practice、research。draft.plan 保存口试、迁移与覆盖。总长度上限 400000 字符。冲突返回 409，先导出备份再刷新 |
| POST /backup/validate | 传 content，校验记录结构和复测来源，不落库。备份文件为 `courseweave.teaching.notebook.v1`，浏览器检查课程和班级编号。恢复到编辑区需再次保存。备份含私有观察，不含教师偏好、文件或整图，不具备防篡改能力 |
| POST /inspection | multipart 上传 file，用本部署的教学后端检查 XLSX。限 1 MB、16 张表、128 列、50000 个单元格。返回行数、隐藏标志、列风险及遮盖预览，不回传原值。CSV 在浏览器处理 |
| POST /trial | 传 text、before、after。正文最多 4000 字，两种教学侧重各最多 500 字。先对两份输入筛查疑似敏感信息，再顺序调用模型两次，返回 before 与 after 的原始输出。教师主动确认才发起，可能产生供应商费用。离线演示不走该接口 |
| POST /evidence | 传 revision、task、knowledgeNodeId。返回本班指定作业与知识点的五维观察与独立复测统计，见下方契约 |
| PUT /memory | 传 revision、mode、preference。OFF 清除，SHORT 有效一小时，LONG 保留至手工清除。过期内容不再返回或注入。到期不代表物理擦除。偏好最多 200 字 |
| POST /evidence-search | 传 graphVersion、knowledgeNodeIds、goal。按图谱检索本班已确认引文，返回前 12 条、覆盖缺口、截断和模型配置状态。详见[引文接口](AI_EVOLUTION.md#教学端新增-api) |
| POST /grounded-prompts | 沿用检索参数，另传一至四个来源 keys。教师确认后才发出目标、所选点名称、临时编号与引文，核验模型返回和当前资料版本，全程不写草稿 |
| POST /prompts | 传 topic、goal、includeMemory。教师确认后才向已配置的模型发送知识点和目标，按选择带入符合时效的教学偏好。教师可放弃草稿 |
| POST /instructions | multipart 传 file，本机提取指导书片段。前端按文件名比对所选附件。输出文件或示例名可能误报，教师确认后决定是否补件 |
| GET /releases?project=pandas | 读取 [PyPI 官方发布源](https://docs.pypi.org/api/feeds/)。仅允许 pandas、numpy、matplotlib、scikit-learn，缓存 15 分钟，最多六条。断网可手动添加。教师核实后才写入本班备课 |
| POST /handoff | 发送以下设计。重新检查教师、班级、设计修订号、有效节点、图谱版本、时间和资源范围。需与本班已保存的设计逐项一致。返回 schema、courseId、classId、referenceId、design、knowledge、resources、plan。引用重试复用，不生成任务或成绩 |

```json
{
  "revision": 2,
  "graphVersion": 3,
  "knowledgeNodeIds": [23],
  "resourceIds": [81, 82],
  "type": "HOMEWORK",
  "title": "线路告警核对",
  "goal": "能解释连接键并验证结果",
  "statement": "比较来源行，提交代码与测试依据。",
  "aiPolicy": "可以用 AI 解释报错，独立完成门店变式。",
  "startAt": "2026-12-21T08:00:00",
  "dueAt": "2026-12-24T20:00:00",
  "probes": "为什么行数一致仍可能漏掉告警？"
}
```

- 交接格式名为 `courseweave.teaching.design.v1`。任务类型支持 HOMEWORK、READING、VIDEO、EXAM、CHECKIN。时间为教学现场本地时间，联调时需约定统一时区。当前文件可由教师编辑，接收方必须通过可信服务重新校验，再决定能否发布。referenceId 固化的是知识点证据，不能代替任务 ID 或整份设计的签名。
- plan 由服务端从已保存的设计提取，只含 coverage、questions、algorithm、scenes、columns、hints。已移除目标的覆盖笔记与不再关联的口试卡不随设计导出。旧设计可能返回空对象。交接不会带上口试判断、匿名代号、迁移结果、课堂观察、教研备忘和偏好。自由文本仍由教师人工复核。
- 向学生提供的字段仅应包括获准的标题、时间、学习目标、任务说明、AI 约定、知识点名称和有权限的资料。禁止将整个交接文件、教师追问、课堂观察或偏好直接发给学生。
- 课堂建议按已答人数计算正确率。回应不足六成先延长思考，回应充分但正确率不足四分之三时建议反例与同伴讨论。阈值是可复核的试验规则，不是评分标准。进度建议以剩余课时除以剩余周数。五维观察将“待核实”单列，优先给首项“需练习”生成一组补教与练习建议。
- 逐行试讲默认保留字幕并等待教师切步。只选浏览器报告为[本地服务的中文语音](https://developer.mozilla.org/en-US/docs/Web/API/SpeechSynthesisVoice/localService)，无语音时显示纯文本提示。试讲不执行脚本中的代码。

## 评估联调的班级汇总

`POST /api/classes/{courseId}/studio/v1/{classId}/evidence` 使用当前教师凭据。应用内只显示和下载结果，不发送给其他组。请求示例采用与上方教学设计一致的编号。

```json
{"revision":2,"task":"线路告警核对","knowledgeNodeId":23}
```

- 成功数据的 schema 为 `courseweave.teaching.evidence.v1`。标识包括 courseId、classId、revision、task、graphVersion、knowledgeNodeId 和 topic。observations 是符合条件的记录数，all.people 是按代号去重后有观察的人数。
- dimensions 每项含 name、shown、practice、unknown，对应已展示、需练习和待核实。all 与 withAiHelp 分别统计所有观察者和明确记录 AI 帮助的子集。每个集合的 people 等于 notScheduled、pending、absent、blank、unverified、passed、needsPractice 之和。只有最后两项构成独立结果分母。详细口径见[课堂证据](TEACHER_SCENARIOS.md)。
- 409 表示修订号或图谱已变、班级关闭、任务设计无法唯一匹配或知识点重名。422 表示知识点不属于本设计、已失效或没有对应证据。仅支持教师核对后的班级级别汇总，接入正式发布服务后应改用稳定任务 ID。接口没有输出学号、代号、逐人判断、原文或成绩。
- 示例联调先用 [recap.srt](demo/recap.srt) 和两条合成观察。不使用真实个人数据。跳转静态资源、身份认证和发放任务由公共或相应团队协同处理。

## 必做范围和验收顺序

| 阶段 | 课程组交付 | 最小验收场景与协作边界 |
|---|---|---|
| 1 基础 | 课程归属、图谱版本、知识点引用与历史 | 本轮提供。并发改同版本只接受一次，重复确认幂等，旧引文可回看 |
| 2 来源 | 正文智能打标、视频时间定位、图谱增量合并 | 教师核对来源后落库，重复导入不重建同一知识点，能跳至页、段或视频片段 |
| 2 来源 | 题目与课件逐步溯源、灵活组卷支持 | 区分提到术语和实际演示，教师确认引用用途。向评估组提供章节、难度和知识点，组卷策略与判分由评估组实施 |
| 2 来源 | 资料版本化与失效引用检查 | 插页、上下文改变、多处匹配和删除分别提示，教师确认只影响新草稿，往届引用仍能打开原文件 |
| 3 备课 | 实验指导书与附件预检 | 同名异格式、缺文件、完全一致，定位原句并展示学生预览，禁止直接改原件 |
| 3 备课 | 实验题反例检查 | 两张 CSV 按单键、双键和重复行规则比对来源行对，行数相同也能揭示错配。正式判分交由评估组 |
| 3 备课 | 课程前沿更新 | 将候选材料、出处、日期与章节关联，教师审核后才能进入课程 |
| 4 课堂 | 翻转课堂与自学评价 | 对照学生自学覆盖与教学目标，漏学和无数据分开。学习向导提供学习记录，评估组提供评价结果 |
| 4 课堂 | 20 秒不计分预测题 | 对比 5/40 和 36/40 全对，单列未回应，教师可反馈继续或补例。学生端收选择，评估组去重统计 |
| 4 课堂 | 进度自适应 | 实际进度超前或落后都生成可解释建议，教师确认才调整，保留原计划 |
| 4 课堂 | 问卷与自学资源比较 | 对比自学材料和课件覆盖，汇总优缺点，教师确认后再用于下一届 |
| 贯穿全程 | 模型记忆分级 | 默认不保留对话，短期记忆到期失效，长期记忆由教师明确确认，支持查看、删除和跨课程隔离 |

## 复验

在 backend 执行 `mvn package`。可选执行 `mvn "-Dtest=GraphHttpBenchmark" "-Djacoco.skip=true" test`。基准使用回环 HTTP、随机端口和独立 H2 内存库，150 个节点、149 条边。每条路径预热 30 次，8 个并发客户端各路径合计 400 次，校验响应码和节点数。日志 CW_BENCH 输出 p50、p95、p99 与每秒请求数。结果仅用于同一环境对照，不是生产容量承诺。

在 frontend 执行 `npm test` 和 `npm run build`。根目录执行 `node scripts/check-scope.mjs teaching origin/main` 与 `node scripts/check-scope.mjs imports`。不修改评估组、公共依赖和启动配置。

### 首轮本机对照数据

在 Windows 11、JDK 21.0.6 上按前述条件运行一次。两组请求共 800 次，响应码与节点数检查全部通过。请求耗时从发送到接收完整响应体，吞吐量包含客户端解析和断言时间。

| 接口 | P50 | P95 | P99 | 每秒请求数 |
|---|---:|---:|---:|---:|
| 单课程整图读取 | 11.93 ms | 17.84 ms | 30.11 ms | 560.2 |
| 单知识点引用校验 | 4.42 ms | 5.50 ms | 5.69 ms | 1770.5 |

另用独立事务验证了六个编辑请求竞争同一版本、六次重复确认、锁住一门课时读取本课与编辑另一门课。尚未覆盖远程数据库、多实例、真实网络、浏览器渲染和外部模型负载。

## 本轮验证结果

在 frontend 用空闲端口执行 `npm.cmd run dev -- --port 5197 --strictPort`，访问[全课图谱](http://127.0.0.1:5197/tests/teaching/classroom.preview.html?page=graph)或[完整工作台](http://127.0.0.1:5197/tests/teaching/classroom.preview.html)。使用单独的未登录端口，全部为合成数据，刷新重置。页面复用原左侧导航。离线导出见[图谱复验](GRAPH_GUIDE.md#复验)。

- 本机 JDK 21，`mvn -o -B -ntp "-Dteacher.output=target/teaching-package" package` 通过 132 项后端测试并生成启动包。此处用独立目录避免 Windows 默认目录中旧 JAR 无法重命名的问题。本机通过 JAVA_TOOL_OPTIONS 预载了与测试依赖相同的 Mockito 5.23.0 agent。另以独立方式运行 `GraphHttpBenchmark` 和 `PackageNewsSmoke`。后者只用公开项目名访问 PyPI，已成功解析 pandas 发布源。默认测试无需该外网连接。
- `TeachingStudioHttpTest` 用独立 H2 数据库、随机端口与真实 multipart 和 JSON 请求验证两班的教师流程，覆盖资料上传、确认、旧接口保护、备份校验、保存、复测汇总、交接字段筛选、冒用他人视频记录拒绝和版本冲突。另以本机回环 HTTP 模型替身验证相同正文与两种教学侧重的请求。图谱生成采用受控的模型返回值，未向在线模型发送课程材料。字幕解析已测试，未运行本地 Whisper 或真实语音播放。
- `npm.cmd test -- --maxWorkers=3` 通过 52 个文件共 329 项。使用 Vue Test Utils、Element Plus 和 jsdom 验证选班保存、学生预览隐藏追问、数字助教切步、去重、覆盖缺项和反例。jsdom 有两条文档导航未模拟提示。另在 1280 × 720 浏览器中使用教学外框和合成数据检查任务、反例、投票、逐步试讲、预检、离线对照、配置撤回与课堂复盘。尚未做真实教室投影与音频验收。
- [智能备课专项](AI_EVOLUTION.md)覆盖本班与先修材料过滤、来源换版、隐私拦截、伪造引用、相近操作区分和独立复测建议。在离线合成页面检查了生成汇总、预览下一课、确认追加、再追加带页码追问并保持未保存。两个独立基准的数字单独列示。
- 图谱专项验证覆盖模板初始化、分支移动与回滚、局部探索、拓扑与成环、引文选择、选点预览、SVG 转义、课堂推演与跨班草稿，以及已上传原件构图时的来源与换版校验。浏览器在 1280 × 720 与 390 × 844 复核合成图谱，在桌面检查了从先修到课堂回讲、选班和取消追加。演示中将二班样例甲的变式证据和结论调整后保存，核对工作台与图谱读到 2 人次独立通过，三班仍为 0 人次。前端自动化覆盖动态网络布局、逐层到达、选材优化、版本拒绝和标签页提示合并。
- `npm run build` 通过。共享主入口产物超过 500 kB，依赖 @vueuse/core 存在纯注释位置警告。教学设计页面按路由加载。未改公共构建配置。
- 工作区检查使用 `node scripts/check-scope.mjs teaching origin/main`、`node scripts/check-scope.mjs imports` 和 `git diff --check`。

本次在独立目录关闭 JaCoCo 运行 GraphHttpBenchmark，增加工作台查询，沿用前述 150 节点与 8 并发条件，1200 次请求均通过断言。不同轮次受机器负载影响。数据仅用于本机复现，不涵盖视频、在线模型或整班真实网络并发。

| 接口 | P50 | P95 | P99 | 每秒请求数 |
|---|---:|---:|---:|---:|
| 单课程整图读取 | 10.21 ms | 15.58 ms | 18.24 ms | 663.6 |
| 工作台概览 | 4.53 ms | 6.04 ms | 8.21 ms | 1642.8 |
| 单知识点引用校验 | 3.21 ms | 4.27 ms | 4.67 ms | 2374.3 |
