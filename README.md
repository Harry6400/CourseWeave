# 文枢 CourseWeave

## Windows 教师版 · Python 编程与数据分析基础

**[下载 Windows 64 位教师包](https://github.com/Harry6400/CourseWeave/releases/latest/download/Wenshu-Windows-x64.zip)**　·　[版本与校验值](https://github.com/Harry6400/CourseWeave/releases/latest)

请使用有仓库读取权限的 GitHub 账号登录。无法访问时，可请课程负责人转交原始 `Wenshu-Windows-x64.zip`。请勿下载页面下方的 Source code。

1. 右键 ZIP，选择「全部解压」。打开 Wenshu 文件夹，双击 **START.cmd**。保持启动窗口开启，浏览器自动进入「边界测试 · 列表正数求和」。无需安装开发环境。
2. 先看学生 01 号和 03 号的作业。两人对负数的处理有何不同？可直接人工评分、写评语，或按下方步骤试用 AI。
3. 在「知识图谱 → 3D 知识球」搜索「左连接」，再到「题库组卷 → 试卷管理」查看「订单与退款 · 独立练习」。备课中心还安排了首次启动后四天的课次。
4. 结束时在启动窗口按回车。再次启动会保留本机操作。若未自动进入课程，复制窗口中的本次地址，或用教师 `demoTeacher`、学生 `demo01` 和窗口中的本机密码登录。

### 用一把 Dify 应用密钥体验 AI

- 在批改页点 **连接 AI 批改**，或点右上角 **连接 AI**。粘贴课程负责人提供的「文枢教学助手」应用密钥，点击「连接」。只需在本次运行中填写一次。没有密钥也能浏览课程和手动批改。
- 点击 **一键评估**，核对建议分和理由。可追问「用 [-2, 0, 3] 举例，解释这个答案是否满足题意」。按需采用、修改并暂存。确认评分和发布成绩由教师操作，发布后用学生账号查看反馈。此练习不计入总评。
- 在 **批量批改与统计 · 补练** 中点击 **AI 生成补练**，检查题目，再决定是否带到任务编辑页。WorkBuddy 组卷是可选功能，批改无需安装它。
- AI 会将所用作答、材料发送到 Dify 和工作流配置的模型服务，可能产生用量费用。请仅使用演示数据。点击「AI 已连接」可断开，退出服务也会清除内存中的密钥。

课程负责人首次使用请先[发布一个教学工作流](joint/delivery/windows/README.md#课程负责人准备一次)，再安全分发应用密钥。包内无本地模型或服务密钥。请始终分发原始 ZIP，避免分享已运行的目录。

[联合版开发说明](joint/README.md) · [演示数据与打包](joint/delivery/windows/README.md) · [WorkBuddy 组卷](joint/cli/README.md) · [接口](joint/delivery/openapi.json)

联合版位于 `joint/`，以 smart-course 的 ffa6841 为基线，融合本组备课、图谱和分析能力。以下为原教师端分组开发说明。

## 原教师端分组开发入口

第 21 组 · 智慧课程 T6-1「课程大脑」教师端

实训讲解第 3 页指定《Python 编程与数据分析基础》。当前教师端按一门课、多个教学班组织，保留原有课程和教学班标识。任务书未要求数据库只能存一门课。

**两组开发先读 [教师端分工与联调](docs/教师端分工.md) 和 [AI 开发指引](AGENTS.md)。** 默认只加载教学版。评估组使用[联合启动方式](docs/教师端分工.md#启动联合版)，无需修改公共路由和配置。

| 负责方 | 前端 | 后端 | 功能 |
|---|---|---|---|
| 课程大脑组 | [teaching](frontend/src/teaching/) | [teaching](backend/src/main/java/com/smartcourse/backend/teaching/) | 课程、班级、学生、资源、图谱、教学 AI |
| 评估专家组 | [assessment](frontend/assessment/) | [assessment](backend/src/assessment/) | 任务中心旧实现、题库组卷、批改、成绩分析、互动答疑 |
| 共同维护 | 教师外框、登录、个人中心、通用组件、路由装配 | 认证、基础档案、共享数据结构、构建配置 | 跨组变更单独集成，两版分别验证 |

## 本地启动

前端使用 Vue 3、TypeScript、Element Plus 和 ECharts，后端使用 Spring Boot 和 JPA。建议使用 Node.js 22.22、JDK 21 和 Maven 3.9。两个终端分别从仓库根目录执行。

**后端**

```sh
cd backend
mvn package
java -jar target/backend-0.0.1-SNAPSHOT.jar
```

**前端**

```sh
cd frontend
npm ci
npm run dev
```

打开 [教师端](http://127.0.0.1:5173)，点击「注册教师账号」。本地开发默认关闭邮件发送，使用示例邮箱，在后端终端查找本次注册的 `verification code`。用工号登录，从工作台开设课程，再进入教学班管理。首次开课会创建默认班级，可以改名。最早建立的教学班 ID 用作目录、图谱和课程资源的标识，当前保留该班，避免删除后关联失效。

默认使用本机 H2 文件库，数据和上传文件分别保存在 `backend/data/` 和 `backend/uploads/`，均不入库。后端监听 127.0.0.1:8080，Vite 转发 `/api` 和 `/uploads`。可通过 `COURSEWEAVE_BACKEND` 指定本地后端地址。原型沿用简化的用户标识和权限校验，仅限本机合成数据开发，不要公网部署或导入真实师生信息。

## 代码与协作范围

基础代码来自协作组提供的上学期工程，保留 Web 教师端和相应后端。学生端、鸿蒙端、原始配置、数据脚本、上传文件和编译产物未引入。

| 模块 | 页面 | 主要接口 |
|---|---|---|
| [教学日程与调课](backend/src/main/java/com/smartcourse/backend/teaching/schedule/README.md) | `/teacher/workbench?view=schedule` | `/api/classes/v1/schedule` |
| [备课审阅与交接](backend/src/main/java/com/smartcourse/backend/teaching/assistant/README.md) | `/teacher/assistant` | `/api/knowledge/v1/assistant` |
| 课程管理与目录 | `/teacher/courses` | `/api/classes`、`/api/ai/course-catalog-draft` |
| 班级管理 | `/teacher/classes` | `/api/classes/{classId}/students` |
| 学生管理 | `/teacher/students` | `/api/teacher/students`、`/api/foundation` |
| [教学资源与班级版本](backend/src/main/java/com/smartcourse/backend/teaching/MATERIALS.md) | `/teacher/resources`、`/teacher/compare` | `/api/resources`、`/api/resources/v1/editions` |
| 知识图谱 | `/teacher/knowledge-graph` | `/api/knowledge/graph`、`/api/knowledge/nodes`、`/api/knowledge/edges` |

教学日程随账号保存。旧课次需要在原浏览器按班打开「本机记录」，核对后手动导入。独立的文枢 CLI 默认连接演示端口 18121，连接本仓库时将 `WENSHU_BASE_URL` 设为教学版 `http://127.0.0.1:8080` 或联合版 `http://127.0.0.1:8081`。网页可独立使用。

接口示例见 [课程侧接口说明](frontend/src/teaching/api/README.md)。运行后可查看 [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) 和 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。

### 联合开发待办

四个评估模块已从原工程按需提取。默认构建不注册这些页面和接口。任务中心拟联合开发，旧页面和提交代码在评估组目录，课程组负责知识点与资料来源。任务主记录和发布服务的最终归属待三组确认。按 T6-1 任务书及课件第 7 页，发布每个任务必须关联至少一个知识点。教师交接包和学习要求均为 `published=false`，下载不会发布任务。教师包可能包含答案和解析，仅供教师核对。

**联合版任务中心仅限合成数据联调。** 查看列表、详情和提交记录不会改写任务状态或成绩。发布和修改已发布任务时，服务端按登录教师复核课程、开放班级、图谱版本及至少一个已确认知识点。草稿可以暂不选点。旧任务保留原状态，缺少课程或图谱版本时请重新选点。详见[任务保存与发布](frontend/assessment/README.md#任务保存与发布)。正式发题前还需核对历史任务，并联调学生端的身份、可见范围、提交和成绩回传。

### 模型能力

模型默认关闭，手工维护仍可使用。选择直连时，在启动后端的同一环境配置以下变量。密钥请由本机环境或密码管理器注入，勿放在前端、命令历史、截图和 Git 中。

| 变量 | 用途 |
|---|---|
| `AI_PROVIDER` | 默认 `disabled`。直连可选 `direct` 或 `responses`，使用 Dify 时选 `dify` |
| `AI_BASE_URL` | 例如 `https://example.invalid/v1`。直连模式下后端分别追加 `/chat/completions` 或 `/responses` |
| `AI_MODEL` | 提供商的模型标识，需与选定的接口协议匹配 |
| `AI_API_KEY` | 后端用作 Bearer 凭据。发生错误时不自动切换服务或重试 |

Dify 另配 `DIFY_BASE_URL` 和 `DIFY_API_KEY`，可分别用 `DIFY_KNOWLEDGE_GRAPH_WORKFLOW_KEY`、`DIFY_COURSE_CATALOG_WORKFLOW_KEY` 指定工作流。工作流需接收 `system_prompt` 以及 `course_context` 或 `catalog_context`，按提示词返回结构化文本。切换配置须重启后端。

**本地试用**　在知识图谱点击「从材料构图」或「从材料增补」，选择「本地提取」，粘贴双表案例并生成预览。核对节点、原句和先修方向后再选取导入。材料解析支持 PPTX、可复制文字的 PDF（最多 150 页）、DOCX、UTF-8 TXT / MD。单文件上限 20 MB，解析正文含定位标记最多 240,000 字符。各功能另有单批限制。扫描件需另做 OCR。

| 操作 | 本机教师端接口与行为 |
|---|---|
| 本地提取 | `POST /api/ai/knowledge-graph-draft/local` 以 multipart 提交 `courseId` 和 `file`，不调用外部模型。核对预览后向 `POST /api/ai/knowledge-graph-draft/{id}/confirm-selection?courseId=…` 提交节点编码与关系序号 |
| 模型预检 | `POST /api/ai/knowledge-graph-draft/jobs` 先在本地预检。确认材料可外发和批次数后才调用 `POST /api/ai/knowledge-graph-draft/jobs/{id}/start`。可能产生费用 |
| 同步模型接口 | 保留 `POST /api/ai/knowledge-graph-draft`。相应的 `/{id}/confirm` 可按节点编码确认追加，兼容旧版整批导入。预览失效后须重新生成 |
| 读取图谱 | `GET /api/knowledge/graph?courseId=…` 需要课程 ID 和本机教师登录标识。节点的 `sourceLocation` 和 `sourceQuote` 用于核对初始来源。该接口尚未面向学生开放 |
| 生成目录 | `POST /api/ai/course-catalog-draft` 同样用 multipart。核对章节后追加为未发布内容 |

已保存资料可用 `POST /api/ai/knowledge-extract` 重新匹配知识点。正文命中、视频时间定位和模型生成的关系都需要教师核对。版本资料可按班沿用旧版或采用新版，草稿不改变原有班级的可见内容。外部模型的兼容性、效果、费用和 Dify 工作流需分别验证。

## 验证

- 在 `frontend/` 运行 `npm test` 和 `npm run build`，检查路由、请求处理、用户状态、类型和生产构建。
- 在 `backend/` 运行 `mvn test`，检查接口范围、同课多班、文档解析、引用校验和导入。直连协议测试在回环地址启动临时 HTTP 服务，验证模型名、认证、禁用状态和限流处理，无需供应商凭据。
- 联合版另在 `frontend/` 运行 `npm run test:assessment` 和 `npm run build:assessment`，在 `backend/` 运行 `mvn -Passessment package`。
