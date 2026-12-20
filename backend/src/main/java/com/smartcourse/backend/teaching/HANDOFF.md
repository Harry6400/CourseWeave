# 文枢 · Python 课程大脑会话交接

更新于 2026-12-20（本机时间 UTC+8）。适用第 21 组智慧课程 T6-1 的教师端课程大脑。本文记录当前工作区的事实、用户要求和待办。早期开发文档保留各阶段的测试与调研记录。

## 接手先看这里

> 请在 E:\smart_lesson 接续「文枢」教师端课程大脑。先执行 git status -sb，再读 AGENTS.md、docs/教师端分工.md 和 backend/src/main/java/com/smartcourse/backend/teaching/HANDOFF.md。保留全部本地未提交和未跟踪成果，先核实分支、服务与两班数据。后续只做 teaching，评估组不动，公共改名独立处理。按本次指定的任务继续，不用额外 credits，普通额度低于 5% 时停止。

### 12 月 20 日 主分支合并核对

本次整合以 `main` 的 `3e7025d` 和 `teaching/course-foundation` 的 `3ed310b` 为父版本，共同祖先为 `ec7e754`。保留独立改名提交 `e7f9090`。合并之前的分支状态、旧端口和测试数见后文历史记录。接口变更见[教学端联调接口](../../../../../../../../frontend/src/teaching/api/README.md)。

| 原冲突文件 | 整合后应保留的行为 |
|---|---|
| AiController.java | 保留外部预览、本地提取、追加和逐项确认，校验资源结果的归属 |
| ClassController.java | 以登录身份创建和管理多门课，保留课程目录、归档与名册限制 |
| KnowledgeController.java | 旧图谱接口和版本化写入共用课程锁，兼容改边端点和层级同步 |
| ResourceController.java | 分页前校验范围，兼容原文查找、跨班复用、版本材料和历史预览 |
| TeacherStudentController.java | 支持按班、Python 默认范围和全部课程查找、导入与导出，复用已有账号 |
| ClassStudentRepository.java | 跨班人数去重、整页学生的班级归属与学生本人选课查询 |
| CourseResourceRepository.java | 按班查找和复用去重，旧资料的直接引用与版本化证据分别处理 |
| KnowledgeNodeRepository.java | 按课程、编码和状态核对节点，支持反查节点归属和子节点保护 |
| AiKnowledgeGraphService.java | 核对父级、层级和环，兼容扩展关系类型 |
| GraphImportService.java | 空图首次确认、选择追加、复用已有节点和版本检查 |
| TeacherCourseAccess.java | 同时核实启用教师、课程首班和班级归属，无课程名的班级按 ID 隔离 |
| ClassControllerTest.java | 核对班级所属教师与创建、查询逻辑 |
| ResourceControllerTest.java | 覆盖上传、显示名、跨班授权、分页和旧接口写入限制 |
| TeacherStudentControllerTest.java | 覆盖教师授权和名册查询 |
| knowledge.ts | 兼容两套预览参数、关系端点与图谱版本 |
| GraphImportDialog.vue | 保留本地提取、智能建议和增量核对入口 |
| TeacherClassesView.vue | 保留按班直达、班级详情和就地成员操作，支持跨班核对 |
| TeacherCourseCatalogView.vue | 保留目录编排、知识点 ID 引用和各班选材 |
| TeacherCourseClassesView.vue | 保留课程分班、学生库和 CSV 入口，可复制邀请码或含班名的邀请 |
| TeacherCoursesView.vue | 保留开课核对、单课编辑和按关键词、院系、学期导出多门课 |
| TeacherKnowledgeGraphView.vue | 浅色关系网为默认图，另可按课程查看资料关系和编辑关联 |
| TeacherResourcesView.vue | 保留按知识点选材、可见范围、批量发布、旧资料和跨课直达 |
| TeacherStudentsView.vue | 支持多课筛选和集中名单，保留外部名单核对与按班操作 |
| TeacherWorkbenchView.vue | 当前课保留搜索、推荐和教案，全部课程单独汇总去重人数、班级、图谱及上传记录 |
| workbench.test.ts | 原有 Python 用例保留，另将多课统计与切回当前班的验证放入 allCoursesWorkbench.test.ts |

图谱恢复表 `teaching_graph_removal` 新增可空的 `structural` 字段，旧记录仍按原方式恢复。接入已有数据库前，先核实版本、备份与迁移策略。隔离测试只使用合成账号和内存数据库。

### 12 月 20 日 教师工作台与跨页查找

- [工作台](http://127.0.0.1:5194/teacher/workbench) 保留侧栏和当前教学班。按开课与班级、备课与选材、课堂教学、课后跟进分组。选定开放班时先列 12 项，展开共 35 项。班级无效时不代选，不展示依赖该班的操作。下方保留本班记录和知识点路径。
- 首页支持查功能、已确认的课程知识点和最近上传的资料。输入「我想导花名册」「课时规划」「zstp」或「RAG」复验。其他教学页点「找功能」或按 Ctrl K、⌘ K 只查功能。方向键选中，回车进入，Esc 先清空再关闭。可见弹窗阻止重叠打开。中文输入法确认候选词时不执行跳转。
- 新任务在前端 teaching 的 `navigation/catalog.ts` 登记名称、口语别名、分组和目标，目标页同时处理首次链接和页内跳转。不要在导航时自动保存、发布或读取两份名单。推荐只读取已有课程概览，按图谱、资料、班级人数和资料关联情况给一个有理由的下一步。过期数据不推荐，资料不全时不判定关联缺口。搜索与推荐不调用外部模型。
- 入口设计参考 [W3C 多种查找方式](https://www.w3.org/WAI/WCAG22/Understanding/multiple-ways.html) 和 [Carbon 搜索范围](https://carbondesignsystem.com/components/search/usage/)。二级选项按 [NN/g 渐进披露](https://www.nngroup.com/articles/progressive-disclosure/) 收起。键盘和选择状态参考 [W3C 组合框交互](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/)。
- 在根目录运行 `node frontend/tests/teaching/benchmarkFinder.mjs`。本机 4,000 个合成节点加 35 个任务，400 次本地查询中位数 0.51 ms，P95 为 1.28 ms。此基准不含网络、渲染和首次建索引。两版前端测试各通过 583、584 项，后端各通过 191、193 项。两版均构建成功。仍有共享入口大包和依赖注解警告。联合版接口文档将教学问题的模型命名为 `GroundedPromptQuestion` 以免与评估问题同名，JSON 字段不变。
- 当前开发分支 `teaching/course-foundation` 从 `ec7e754` 起步，公共改名已独立提交为 `e7f9090`。检查远端时 `origin/main` 已到 `3e7025d`，集成前需要核对并行的教学改动。下方各节的旧端口、未提交文件数量、测试数和同步状态仅记录当时的快照。

### 12 月 20 日 图谱以外九个教师模块

- 用户已认可当前知识图谱。保留浅色关系网、左侧导航与分组边界。本轮只改 teaching。在 [工作台](http://127.0.0.1:5194/teacher/workbench) 选第 14 单元的「检索增强生成 RAG」，从同一班级与图谱版本进入教学雷达、问课程或路径规划。雷达支持按引文、设计、观察和独立复测检查单元，再点单元筛跟进表。资料和课堂记录缺失时分别标记下限。
- 后端 teaching 的 `TeachingOverview` 为 `GET /api/knowledge/v1/overview` 的 `data.graph.nodes[]` 增加可空的 `parentId`。例如 `{"id":124,"nodeName":"检索增强生成 RAG","nodeCode":"AI14","level":1,"courseId":91,"status":"CONFIRMED","parentId":118}`。仅接受本课已确认节点，先看显式父节点，再从最早的有效 CONTAINS 补充。边列表仍只返回先修关系。旧客户端可以忽略此字段，工作台读旧接口时会回到知识点列表。单元展示复用已有图谱分组规则，不把推测的邻接组当作教学单元。
- [问课程](http://127.0.0.1:5194/teacher/ask) 使用本课名称唯一的已确认 Python 例题，只在本地比对预测输出。路径规划比较 15、30、45、90 分钟的安排，单课时起点标出省略项并保留至少 3 分钟练习。[教学设计](http://127.0.0.1:5194/teacher/studio) 支持两条课堂路线和 15、30、45 分钟预演。版本一致并已关联才可试讲或追加到教师追问，追加可撤销。保留演示一班原 V1 草稿，教师自行核对版本。
- 资源页按单元及班级可见范围核对已发布材料。选定班级且资料完整才可从缺口预填上传表单。课程管理新增开课核对，切班同步工作台和名单链接。班级管理只在主动核对时读取两份开放班名单，按学生 ID 去重。学生管理在单班内按完整学号本地核对，收起或切班即清空输入，不导入或改写名单。
- 本机 5194 连 8094，当前后端包在 `backend/target/module-upgrades-20261220`，沿用 `backend/target/night-20261220-live` 的隔离 H2，图谱 V85。邮件和外部模型关闭。下方包名是历史快照。重启前核对进程与数据库归属，无需重置。
- 前端 67 个测试文件共 555 项通过，含本轮 13 项跨页和名单测试。生产构建通过，仍有分块大小与依赖注解提示。后端隔离打包 191 项通过。浏览器复核九个模块，两演示班均为空，非空交集和分页异常通过合成测试验证。imports 和 git diff --check 通过，teaching 检查仍报告原有九份公共改动，与本轮开始的文件指纹一致。

### 12 月 20 日 Python AI 单元与图谱层级

- 本机 [机器学习与预测](http://127.0.0.1:5194/teacher/knowledge-graph?view=panorama&node=机器学习与预测) 和 [大模型与检索问答](http://127.0.0.1:5194/teacher/knowledge-graph?view=panorama&node=大模型与检索问答) 可用原演练教师查看。8094 使用 `backend/target/ai-units-20261220` 下的包，复用 `backend/target/night-20261220-live` 隔离 H2，邮件和模型关闭。下方包名和 V84 属于此前快照。重启前核对进程与数据库归属。
- 演示课 1 在 V85 有 14 个单元、113 个知识点和 363 条关系。演示教师通过「补齐图谱 → 选中 AI 专题 → 核对变更」增补 2 个单元、16 个知识点和 45 条关系。已有同名异码的 10 项仍需核对，未强制合并，原有「滑动窗口统计」及一班《核对告警》V1 保留。其他课程需教师自行预览确认。
- `PythonAiOutline` 通过稳定编码向全课模板追加 PU13、PU14 及 AI01 至 AI16。全课模板有 14 个单元、112 个知识点和 345 条关系。保留原 108 项与 300 条边的顺序，首课模板仍为 12 点。新练习只用 Python 标准库。向量与模型输出均为教学示例，投屏和备课共享同一份练习。更新练习后须检查代码及导入，再更新 `pythonCardsParity.py` 的校验值。
- 绿色标题块代表单元。点击标题块或通过顶部目录切换时，单元内按直接先修关系给出建议顺序，平行分支按课程原序打破并列。遇到单元内先修环、缺失先修引用或直接子项超过 99 时省略编号。虚线表示归属，流动光点沿先修方向移动。点击具体点恢复直接关系高亮。全课图谱直达可给已有节点链接加 `view=panorama`，默认链接仍按原规则进入局部视图。

### 12 月 20 日课程关系网

- 全课图谱默认使用浅色连续画布，初始视野围绕选中点，每个可见节点保留名称。鼠标拖动空白处平移，滚轮围绕指针缩放，触屏支持双指缩放。点击节点后镜头居中，只突出该点、直接关联点及其连线。点空白处清除高亮并保留视野。使用底部「进入主题」切换到单元视图。普通浏览会淡化远距离连线，点选可核对直接关系。缩放范围为 50% 至 200%。

- 隔离演示见[全课图谱](http://127.0.0.1:5194/teacher/knowledge-graph)。8094 现用 `backend/target/network-course-20261220` 的包，沿用 `backend/target/night-20261220-live` 独立 H2。下方其他端口、包和数据为旧快照。服务可能停止，重启前先核实进程及数据库归属。合成数据库未提交到 Git，其他教师课程不会被自动填图。
- 本机演示课 1 在 V84 有 109 个点、318 条边，含 12 个单元。原有 10 个知识点和 17 条边未变。用 Python 模板补缺，同名异码点保留原编号，按课程内容补关系。手动新增「滑动窗口统计」，直接先修为数据排序、日期解析与时间差、均值与中位数。一班《核对告警》留在 V1，需教师核对图谱后再采用新版本。两班记录仍为修订 3 和 0。旧观察与复测不能直接当作新图谱下的反馈。
- 全景中 SVG 关系与 Canvas 光点共享曲线。光点只说明先修方向。回溯、推演仅点亮当前层的有效先修边。可切换浅色、暂停，默认尊重系统减少动态效果设置。小图与单元可切换卡片。
- 图谱页可见且未编辑时每 6 秒查询 `GET /api/knowledge/v1/graph-version?courseId=1`，返回的 `data` 形如 `{"courseId":1,"graphVersion":84}`。权限与完整图谱一致。版本上升或收到图谱变更通知后重读本课，旧服务缺少接口时仍可用跨标签通知与手动刷新。班级变更需手动刷新以重新确认归属。

### 12 月 20 日日间修复

- 下方 416 项快照和 5186、8086 端口为早期交接记录。本轮开工时已有 455 项，9 项公共改名完整保留。原站未在线。隔离验证使用本机 5194 和 8094、独立 H2 合成数据、关闭模型与邮件，重启时使用 `backend/target/day-repairs-20261220` 下的包。先检查端口和进程归属。勿用演示库覆盖其他数据库。
- 课程大脑接口同名类型已消歧。以 `TeachingOpenApiTest` 核对实际 HTTP 文档。修复损坏的历史用途误关联，补充资料重匹配、图谱预览和指导书边界测试。选材仍在最多 12 个有覆盖的知识点内求最少资料组合，保留同分顺序。
- [追问出处、换版影响与教案留存](LESSON_LIBRARY.md) 说明新字段和旧笔记兼容方式。[检索测评](AI_EVOLUTION.md) 区分陶艺首测、调整后的复测与运动会回归。部分跨知识点问题仍需教师手选。未启用真实模型。
- 下一次优先核对真实教师在跨知识点问题上需要怎样修改选材。课堂设备、联合模式与任务发布仍需各自验收。当前用户要求功能优先，保留侧栏与现有界面风格。

- **继续用本地原目录。** 分支 `teaching/course-foundation`，远程仓库 [Harry6400/CourseWeave](https://github.com/Harry6400/CourseWeave)。交接时 HEAD 与本地记录的 `origin/main` 都是 `ec7e7549b969530e4bc61c69cf37481e7fc824b4`。本轮没有拉取远端、暂存、提交或推送。远端后续可能变化。
- **工作区就是当前成果。** 包含大量新文件。单看 `git diff` 会漏掉未跟踪文件。先运行 `git status --short --untracked-files=all`。仅重新克隆仓库无法取得这批成果。先对照本地与备份，再决定是否同步远端。禁止直接清理、重置、覆盖本地文件或整库暂存。
- **交接快照** 共 416 个文件，其中 45 个已修改、371 个未跟踪。教学组 407 个，按前端源码、前端测试与演示、后端源码与说明、后端测试分别为 178、67、121、41 个。另有 9 个公共改名文件。随会话提供的 `文枢-会话交接.zip` 是相对上述基线的增量备份，内有教学组文件、公共改名补丁和校验清单。原目录完好时不需要解压覆盖。
- **交接时的入口** 为 [实站工作台](http://127.0.0.1:5186/teacher/workbench)、[教学雷达](http://127.0.0.1:5186/teacher/radar)、[知识图谱](http://127.0.0.1:5186/teacher/knowledge-graph)、[接口文档](http://127.0.0.1:8086/swagger-ui/index.html)。端口在会话结束后可能关闭。先探测，再按第 6 节启动。
- **本轮收尾只做品牌回改和交接。** 网站中文名统一为「文枢」。保留 CourseWeave 仓库名、技术标识、路由、数据文件及历史课程。改名不改变权限、接口或组别分工。正式任务发布、学生端和外部模型仍需联调。

## 1. 用户定下的约束

| 主题 | 后续开发必须保留 |
|---|---|
| 产品边界 | 我们只负责教师端「课程大脑」组。当前只围绕《Python编程与数据分析基础》这门课，多教学班共享课程结构。保留历史数据和后续协作扩展空间。 |
| 分组和提交 | 隔离本组开发，别人负责的业务不要动。联合运行只用于联调。公共改名和教学成果分开提交。本次按授权合并到主分支。 |
| 交互与美术 | 延续主页色系和左侧栏框架，逐模块优化布局、信息层次、可用性和动效。后来明确允许为总控大脑增加独立侧栏入口，已增加教学雷达、问课程和路径规划。保留清楚的空态、错误提示、键盘可用性、暂停和减弱动效。 |
| 图谱优先 | 最看重知识图谱的智能性、内容密度、交互和视觉质量。要像可探索的关系网络，能追溯先修、推演影响、查材料和触发备课。动画必须对应真实关系或可核查的事件，不编造学习流量和班级表现。 |
| 全流程智能化 | 从上传、构图、核对、选材、备课、课堂观察到复测反馈需贯通。给出来源和下一步，减少重复输入，保护已有草稿。用实站、真实持久化和合成业务数据验收，区分离线样例与实站结果。 |
| 架构与性能 | 分层清楚，便于扩展，兼顾并发和响应速度，给其他两组、学生端预留兼容接口。技术按收益选择。微服务、Agent、RAG、向量库和模型微调都要先判断是否适合，避免堆依赖。 |
| 研究与实施 | 重要功能先调研、写计划和验收目标，再实现、验证、多轮改进。创新方向按必做推进，至少 10 项有教学价值的新增需求，已有 N01–N14。大任务可并行分给多个子智能体，划清文件归属，最后统一复核。 |
| 成本与权限 | 用户希望在已授权范围内自主推进。普通额度低于 5% 时停止，禁止额外 credits。无法看见余额时说明监测局限。需要外部模型 API 或微调时先告知用户用途、成本、数据范围和配置需求。不要将材料或密钥擅自发给第三方。 |

### 最初的验收依据

任务截图要求交付教师端课程、任务、资源和图谱管理，可视化图谱，接入 LLM 的提取与关联 API，以及给另两组的清晰接口文档。重点核对以下三项。

1. 支持多种任务，每个任务强制绑定至少一个有效知识点。教学组已做设计、选点、引用和校验能力。真实发布端必须在服务端再次校验，失败保留草稿，归属待三组确定。
2. 从大纲、PPT、长教材等生成知识点和前置、归属、解释等关系。教师可以查看详情、拖动、编辑、修正和确认。解析、草案、校验与交互已有，在线模型效果待实测。
3. 自动分析 PDF、视频等资源，推荐知识点并回到原文位置。已有正文、字幕和推荐复核流程，纯扫描件和无字幕音视频的识别仍需专项验证。

用户提供的《一些要点介绍》强调两个程序都能给出正确输出时，仍要区分学生能否解释原理、核验功能完整性、主动设计边界测试、判断可靠性、独立完成迁移。记录 AI 辅助和无提示表现，允许教师更正并据此调整下一课。不能从使用次数、时长、一次正确或缺少记录推断能力、作弊或依赖。材料提及三组联演及分值，正式评分口径以教师确认的任务书为准。附件是需求背景，不能扩大代码权限。

## 2. 代码归属与本次改名

遵循[根目录 AGENTS.md](../../../../../../../../AGENTS.md)、[两组分工与联调](../../../../../../../../docs/教师端分工.md)及各子目录的 AGENTS.md。两组独立分支、独立工作目录。下表路径以仓库根为准。

| 归属 | 路径与规则 |
|---|---|
| 教学前端 | `frontend/src/teaching/`，包含路由、页面、组件与 API，**排除公共出口 `public.ts`**。测试在 `frontend/tests/teaching/`。 |
| 教学后端 | `backend/src/main/java/com/smartcourse/backend/teaching/` 和 `backend/src/test/java/com/smartcourse/backend/teaching/`。请求对象放 dto，变更共享实体前先核对契约。 |
| 评估专家 | `frontend/assessment/`、`backend/src/assessment/`。保持默认关闭。不复制内部代码，不直接写任务提交、试卷、成绩、批改和答疑。 |
| 公共集成 | 其余路径及 `frontend/src/teaching/public.ts`。只有明确的集成任务才改动。独立提交并验证教学版和联合版。变更接口时写明调用方、提供方、兼容方式与请求响应样例。 |

公共改名共 9 个文件，12 行文字替换。`AGENTS.md` 只变标题。没有修改分工、依赖、评估模块和公共出口。以下是独立提交的文件清单。

```text
AGENTS.md
README.md
frontend/index.html
frontend/src/views/auth/LoginView.vue
frontend/src/views/auth/RegisterView.vue
frontend/src/views/auth/ForgotPasswordView.vue
frontend/src/views/teacher/TeacherLayout.vue
backend/src/main/java/com/smartcourse/backend/config/OpenApiConfig.java
backend/src/main/java/com/smartcourse/backend/service/VerificationCodeService.java
```

教学范围内同步名称的位置为本目录的 `DEVELOPMENT_PLAN.md` 和 `frontend/tests/teaching/` 下的 `buildGraphDemo.mjs`、`classroom.preview.html`、`graphDemo.ts`。源码与接口文档、验证码邮件模板、登录注册和找回密码、侧栏和浏览器标题均使用新名称。未实际发送邮件。

提交时只暂存本次应提交的文件，不能混入凭据、真实师生数据、原始压缩包、数据库、录屏、构建产物或本地交接包。禁用全库格式化、无差别替换、以清空或还原他人文件来消除边界告警的做法。

## 3. 现有成果和代码入口

下表路由均从 `/teacher/` 起算。菜单在 `frontend/src/teaching/routes.ts`，页面在 `views/`。登录、外框和个人中心属于公共区。

| 入口 | 能做什么 | 接手优先查 |
|---|---|---|
| 工作台 `workbench` | 选班、查看建议及来源，核查引文、设计、观察和复测。支持回放依据、带材料去备课、查看回讲路径。 | `workbench/`、`views/TeacherWorkbenchView.vue` |
| 教学雷达 `radar` | 按知识点看四类证据覆盖，筛需复练、待复测、缺引文和缺设计。可对照其他班，区分记录不完整与确实为空。 | `views/TeachingBrain.vue`、`brain/context.ts`、`brain/RadarView.vue` |
| 问课程 `ask` | 用本班记录和图结构回答先讲什么、前置是什么、哪些需要回讲等问题。给出原因和可去的节点，材料或记录不全时限制建议。 | `brain/ask/askCourse.ts`、`graph/coaching/` |
| 路径规划 `planner` | 按目标、起点、先修依赖与时长排课。循环、缺失、不可达会提示。可按课时带入设计，经教师核对后再保存。 | `brain/planner/schedule.ts`、`PathPlanner.vue` |
| 课程管理 `courses` | 单课多班、章节目录、草案预览和追加。子路由 `courses/:courseId/catalog` 及 `courses/:courseId/classes`。 | `views/TeacherCourse*.vue`、后端 `service/TeacherCourseAccess.java` |
| 班级管理 `classes` | 新建、编辑、开放、邀请码、筛选、批量导入及导出，保护承载课程的首班。 | `views/TeacherClassesView.vue`、`controller/ClassController.java` |
| 学生管理 `students` | 分班查看与维护教学名单、核对导入。实站演示班名单为空，课堂观察使用教师录入的匿名样例。 | `views/TeacherStudentsView.vue`、后端 `roster/` |
| 教学资源 `resources` | 上传、版本对照、按班可见、私有原件、定位页码或单元格、推荐打标、引文复核和撤销。 | `resource/`、后端 `material/`、`extraction/` |
| 教学设计 `studio` | 编程、阅读、视频、测验、签到五种设计，选择 1–100 个已确认知识点，预检附件、目标与难度，教师备份和交接，课堂推演、观察、复测、差异化与教案库。 | `studio/useTeachingStudio.ts`、后端 `studio/`、`library/` |
| 知识图谱 `knowledge-graph` | 课件草案、人工增删改、关系校验、版本核对、模板增补、搜索、拖动、局部探索、班级视角、先修回溯、影响推演与选材。 | `graph/atlas/`、`graph/topology.ts`、后端 `knowledge/`、`insight/` |

### 图谱、交互和算法

- 小图在 `graph/atlas/lessonStars.ts` 布局，综合边长、逆向先修与穿过其他节点的代价，避免切换班级就打乱位置。全课图由 `CoursePanorama.vue`、`mesh.ts`、`constellation.ts` 等分组呈现。`constellation.css` 和 `useReflow.ts` 处理视觉反馈与重排。重点测试 12 点实站和大图两种规模。
- 完整 Python 模板含 **12 个单元、96 个知识点、300 条关系**。支持先看增补建议再决定写入。不能把模板规模当作上传一个课件后的实测数量。画布支持深浅色、放大、聚焦、暂停和键盘操作。影响传播展示依赖拓扑，不能解读为有学生正在学习。
- 选材逻辑在 `resource/materialPath.ts`。结合班级可见性、已确认引文和先修关系，优先用较少资料覆盖目标，给出仍缺少的内容。工作台的依据回放在证据缺失处停止。跨页面传递班级、版本、知识点和资源，教师核对后合并，保存动作显式执行。
- 本轮实站试过「列表与字典 → 数据框 → 表连接 → 多键连接」。45 分钟方案中讲解 29 分钟、练习 16 分钟，改为 15 分钟可拆 3 课时。取第 3 课时仅带入目标点，选择「保持原稿」未覆盖已有设计。结果取决于图谱版本和教师输入。

### 14 个教师场景

N01 到 N14 都有教师端入口或操作路径。具体步骤及缺口见[场景验收表](TEACHER_SCENARIOS.md)。实际课堂效果待教师试用。

| 编号 | 要解决的教学问题 |
|---|---|
| N01–N03 | 对照同结果代码发起口试追问、逐级提示并保留独立环节、按常见错因组织集中回讲。 |
| N04–N07 | 预查代码和环境兼容性、核对教材与模型说法、对照目标覆盖矩阵、换数据或情境出迁移题。 |
| N08–N10 | 数字助教按步骤讲变量变化、双语解释报错、资料隐私预检。数字助教使用原创图形、讲稿、字幕及可用的浏览器语音。没有真人视频或声音克隆。 |
| N11–N14 | 延迟独立复测、同伴角色轮换、固定样例回归对照、课后复盘与课程更新。 |

## 4. 关键设计与容易踩的坑

**架构决定**　前端 Vue 3、TypeScript、Element Plus，结合 ECharts、SVG、CSS 与 Web Animations。后端 Spring Boot 4.1.0 模块化单体、JPA 和本地 H2。按教学能力组织包，用本地事务处理图谱、引用和归属一致性。保持默认教学版和可选联合版。当前没有独立微服务、向量数据库或自主发布的多 Agent 服务。

1. **课程与班级分开传。** 同一教师首个符合条件的 Python 教学班 ID 暂作 `courseId`，`classId` 是当前教学班。共享图谱和目录，独立核对班级材料权限、教案、观察和复测。切到二班不能把课程 ID 顺手改成二班 ID。首班不可随意删除。将来独立课程表需要专门迁移。
2. **版本和草稿。** 图谱看 `graphVersion`，班级记录看 `revision`，资料保留各版本。校验教师归属、课程、班级、已确认节点和可见性。过期响应不能覆盖新班级或新选择。跨标签更新提示、版本冲突和未保存保护都应保留。设计、预览、发布三者分开。
3. **解析与来源。** 本地可读 Python、Notebook、正文、带文本层 PDF、课件和字幕。解析代码不执行用户代码。文档解析关注 20 MB、PDF 150 页、24 万字符和分段限制，具体以 `MaterialText` 与各入口校验为准。视频可搭配 SRT/VTT，转写依赖 `teaching.whisper.executable` 与 `teaching.whisper.model`。不要宣称任意扫描件和无字幕视频都能识别。
4. **检索和生成。** 后端 `grounding/` 中 `EvidenceSearch`、`EvidenceRanker` 按权限和版本筛选，用 BM25、Python 术语及一层先修扩展检索，去重后控制证据条数。`GroundedPrompts` 支持本地模板和受约束生成，核对引文。节点确认与资料引文确认是两次不同的教师决策。「问课程」主要使用图谱规则和班级证据。
5. **资源和并发。** `MaterialJobs` 默认限制并发 4，可通过 `teaching.ai.max-concurrent` 调整，超限有 429 业务提示。图谱任务和预览暂驻内存，有容量及有效期限制。进程重启后应重新生成未确认的预览。已保存的数据由数据库承载。图谱目前整图读取，前端按密度折叠与聚焦。多实例与课堂峰值仍需验证。
6. **真实模型接入。** `AI_PROVIDER` 默认 `disabled`。直连可配置 `direct`、`AI_BASE_URL`、`AI_MODEL` 和 `AI_API_KEY`，后端追加 `/chat/completions`。Dify 使用 `dify`、`DIFY_BASE_URL`、`DIFY_API_KEY`，专用工作流另配 `DIFY_KNOWLEDGE_GRAPH_WORKFLOW_KEY` 和 `DIFY_COURSE_CATALOG_WORKFLOW_KEY`。仅在获准的后端运行环境配置并重启，切记移除启动示例中的强制禁用参数。真实外部模型、计费、效果和合规边界尚未验证。详见 [AI 演进](AI_EVOLUTION.md)。

## 5. 从课件到复测，怎样验证数据流

**先看已保存的班级，避免重复写入。** 2026-12-19 在教学版用合成数据走过流程，12 月 20 日更名重启后又从接口读回。这里是一次快照，后续编辑会改变数字。示例 ID 仅属于本机实训库。

| 步骤 | 本机可核对的结果 |
|---|---|
| 1. 教学资源 | Python 数据分析一班可见 `Python-双表连接与告警核验.ipynb`，资源 1、修订 1、5,853 字节。原件 SHA-256 与实机样例一致。 |
| 2. 构图 | 从材料本地提取，核对候选、关系并确认。`courseId=1`，图谱 V1，12 个节点、20 条边，其中 8 条先修。「多键连接」为节点 5。未调用付费模型。 |
| 3. 引文和选材 | 同版资源有 16 个候选，教师确认 9 条，覆盖 8 个知识点。「多键连接」有 2 条，对应 Notebook 第 4、8 个单元格。可从图谱或工作台带入备课。 |
| 4. 教学设计 | 一班 `classId=1`，记录修订 8。教案《六行都对吗？线路与告警的双键核验》保留数据框、多键连接两项目标和资源 1。检查按线路和日期连接、用来源行编号识别同为六行却漏配的反例。 |
| 5. 教师反馈 | 多键连接有 1 份设计、2 人次观察、2 人次独立复测，1 通过、1 需复练。用边界反例指导下一步。数据来自教师模拟录入，不能据此认定已接入学生端或推算全班掌握率。 |
| 6. 隔离核验 | 切换 Python 数据分析二班 `classId=2`，课程图谱仍 V1，班级记录修订 0，没有一班的备课、引文或复测记录。回到一班后能复现原记录。 |

在新合成测试环境重做时，用单独的测试教师、两个开放班和空图。依次操作「教学资源上传 → 从材料构图预览 → 确认图谱 → 对同版原件重新匹配并确认引文 → 选材备课 → 核对后合并 → 保存本班记录 → 记录观察 → 保存复测 → 再保存本班记录 → 工作台和教学雷达换班核对 → 刷新重读」。图谱写入和原件匹配分两步，后者失败先看版本，避免重复导入。

只读核查可通过已登录的前端或有权访问的 API 客户端完成。下面路径相对 `/api`，数字只用于上述实训库。不要把身份凭据写入文档、测试数据或命令历史。

```http
GET /knowledge/graph?courseId=1
GET /resources/v1/editions/1?courseId=1
GET /classes/1/studio/v1/1
GET /knowledge/v1/insights?courseId=1&classId=1&graphVersion=1
GET /knowledge/v1/insights?courseId=1&classId=2&graphVersion=1
```

**离线演示**　当前新版包为 `文枢-Python离线演示.zip`。解压后读 `开始体验.md`。`Python-Graph.html` 看全课动态图，`Python-Classroom.html` 看课堂联动，`Python-Upgrade.html` 预览给旧图补点，`Python-Worksheet.html` 是无答案练习单。`demo/` 包含教师数据和验证用 Notebook，不应整包发给学生。`实机样例/` 有此次联调的 Notebook 和独立核验 JSON。离线版同页内存保存，刷新重置，不能上传、联网调用模型或写入实站。旧导出包留作历史，以新版为准。

## 6. 启动与复验

本机验证环境为 JDK 21.0.6、Maven 3.9.10、Node 24.16.0。新环境先按[仓库启动说明](../../../../../../../../README.md)安装依赖。此处使用专用实训端口和数据库。避免打断其他窗口的 5173、8080 或 5197。5197 曾用于合成预览。

先在根目录看现状，不需要为交接重启正常服务。

```powershell
Set-Location E:\smart_lesson
git status -sb
git rev-parse HEAD
git status --short --untracked-files=all
(Invoke-RestMethod 'http://127.0.0.1:8086/v3/api-docs' -TimeoutSec 5).info.title
(Invoke-WebRequest 'http://127.0.0.1:5186/teacher/workbench' -UseBasicParsing -TimeoutSec 5).StatusCode
```

后端文档标题预期为「文枢教师端接口」，前端预期 HTTP 200。服务不可用时再分别启动。已运行同一 H2 库时不能另开第二个写入进程。排查端口冲突先确认进程归属。不要清空 `backend/data/python-flow/`，其中有本机 H2、私有原件和上传目录，均不进 Git 或交接包。

后端窗口，从 `backend` 启动以保持相对路径正确。已有可用包时可直接从 Java 命令开始。

```powershell
Set-Location E:\smart_lesson\backend
mvn.cmd -B -ntp "-Dteacher.output=target/wenshu-teaching" package
if ($LASTEXITCODE -ne 0) { throw '后端打包失败' }
& "$env:JAVA_HOME\bin\java.exe" "-Dfile.encoding=UTF-8" -jar target/wenshu-teaching/backend-0.0.1-SNAPSHOT.jar `
  --server.address=127.0.0.1 --server.port=8086 --smart-course.mail.enabled=false --ai.provider=disabled `
  "--spring.datasource.url=jdbc:h2:file:./data/python-flow/courseweave;MODE=MySQL;DATABASE_TO_LOWER=TRUE" `
  --file.upload-dir=./data/python-flow/uploads --teaching.material-private-dir=./data/python-flow/originals
```

前端窗口。保持 API 指向同一实训库。使用已有本机测试登录态，失效时按本机授权流程重新登录，不能使用真实师生资料。

```powershell
Set-Location E:\smart_lesson\frontend
$env:COURSEWEAVE_BACKEND="http://127.0.0.1:8086"
npm.cmd run dev -- --host 127.0.0.1 --port 5186 --strictPort
```

## 7. 验证记录与检查命令

| 检查 | 2026-12-20 交接结果 |
|---|---|
| 教学版前端 | 56 个测试文件，353 项通过，生产构建成功。首次与多项构建并行时 `brainHub.test.ts` 有一个等待超时，限制为 2 个 worker 后完整复跑通过。 |
| 联合版前端 | 57 个测试文件，354 项通过，生产构建成功。用当前源码的隔离副本安装独立评估依赖验证，未改原目录下的评估组文件。 |
| 后端 | 教学版 132 项、联合版 134 项通过，两版均打包成功。联合版一度遭遇 Maven 镜像握手问题，本机临时 settings 重试成功。 |
| 实站与离线 | 实站班级页标题、左栏文枢和 10 个入口已查看，两个构建 HTML 标题已核对，Swagger 可打开，后端重启后两班数据已读回。三份离线教师页面已重新生成。 |
| 边界 | `imports` 与 `git diff --check` 通过。两种 `teaching` 范围检查当前均返回非零，逐项为第 2 节的 9 个公共改名文件。不得把这个状态写作全绿。 |
| 警告 | 构建仍有较大前端分包提示、第三方注解警告，测试环境有 jsdom 导航提示。需另行评估首屏与分包。上述构建与单测不涵盖真实学生端联调、真实外部模型质量或生产负载。 |

根目录检查。拆分前若出现第 2 节之外的公共或评估文件，先查来源。未来按授权分离提交后，教学组分支应基于不含额外公共变更的正确基线重新核验。不要改检查脚本。

```powershell
node scripts/check-scope.mjs teaching
node scripts/check-scope.mjs teaching origin/main
node scripts/check-scope.mjs imports
git diff --check
```

前端复跑，从 `frontend` 执行。前两条为默认教学版。后两条只用于联合验证，评估独立依赖未安装时按分工文档在隔离副本执行 `npm.cmd ci --prefix assessment`。不要为修编译问题直接拷贝评估代码到教学组。

```powershell
npm.cmd test -- --maxWorkers=2
npm.cmd run build
npm.cmd run test:assessment -- --maxWorkers=3
npm.cmd run build:assessment
```

后端复跑，从 `backend` 执行。用独立输出目录，避免替换运行中的 jar。若外部镜像不可用，查本机缓存与镜像配置。本轮临时文件 `target/wenshu-check/verify-maven.xml` 只用于本机排障，不依赖它作为工程配置。

```powershell
mvn.cmd -B -ntp "-Dteacher.output=target/check-teaching" package
mvn.cmd -B -ntp -Passessment "-Dteacher.output=target/check-joint" package
```

## 8. 后续优先事项

以下是技术建议，下一会话按用户指定的目标选择。

1. **先保护成果再同步。** 对照工作区、独立改名补丁和源码备份。确认分支与远端差异后再决定集成顺序。确保在教学组独立改动集上通过范围检查。
2. **确定三组交接契约。** 教学组提供课程、班级、知识点、资料来源、版本和有效性验证。三组需确认任务唯一主记录和发布服务归属。发布方拦截空关联、跨课程、未确认、失效和不可见引用，保留草稿。用同一任务 ID 接通发布、学生提交、评估回传与教师复测，避免重复建表。优先复用[开发与联调说明](README.md)中的接口、样例和 OpenAPI。
3. **核验模型收益。** 用户愿意提供模型能力，需要接入时先说明选择和数据范围。在同一批合成课件对比本地与模型的节点准确性、前置方向、引文命中、教师修订量、耗时和费用。补测超时、坏 JSON、虚构引用与降级。先量化不足，再考虑混合检索、向量索引和微调。
4. **提升实际教学体验。** 让教师完成上传到反馈的连续任务，记录误点、重复输入、等待和放弃位置。优先处理图谱密集度、窄屏、减少动态效果、无结果解释和保存冲突。用新课件、多班来回切换、资料换版和局部缺失验证结果，避免只为已知样例优化。
5. **上线前另行验收。** 现有教师身份机制只适用于本机原型。需由公共集成完善鉴权、旧静态文件访问、隐私及生产数据迁移。教学组需核验 OCR、音视频、PDF 定位、并发、持久任务恢复、首屏包体和全图加载。未解决前不导入真实资料，不开放公网。

## 9. 文档索引

| 要继续的工作 | 从这里读 |
|---|---|
| 任务书、创新清单和早期调研 | [开发计划](DEVELOPMENT_PLAN.md) · [14 个教师场景](TEACHER_SCENARIOS.md) |
| 架构、接口和技术选择 | [本组开发记录](README.md) · [智能备课与引文检索](AI_EVOLUTION.md) |
| 图谱和视觉 | [图谱指南](GRAPH_GUIDE.md) · [关系网络](TEACHING_NETWORK.md) · [动效设计](MOTION_DESIGN.md) |
| 教师实际流程 | [课堂全流程](TEACHING_FLOW.md) · [班级证据](MAP_INSIGHTS.md) · [资料原件和版本](MATERIALS.md) |
| 备课、推演和演示 | [教案库](LESSON_LIBRARY.md) · [差异化](DIFFERENTIATION.md) · [Python 推演](PYTHON_LAB.md) · [合成数据与演示步骤](demo/DEMO.md) |
