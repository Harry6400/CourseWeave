# 课脉 CourseWeave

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

打开 [教师端](http://127.0.0.1:5173)，点击「立即注册」。本地开发默认关闭邮件发送，使用示例邮箱，在后端终端查找本次注册的 `verification code`。用工号登录，从工作台开设课程，再进入教学班管理。首次开课会创建默认班级，可以改名。最早建立的教学班 ID 用作目录、图谱和课程资源的标识，当前保留该班，避免删除后关联失效。

默认使用本机 H2 文件库，数据和上传文件分别保存在 `backend/data/` 和 `backend/uploads/`，均不入库。后端监听 127.0.0.1:8080，Vite 转发 `/api` 和 `/uploads`。可通过 `COURSEWEAVE_BACKEND` 指定本地后端地址。原型沿用简化的用户标识和权限校验，仅限本机合成数据开发，不要公网部署或导入真实师生信息。

## 代码与协作范围

基础代码来自协作组提供的上学期工程，保留 Web 教师端和相应后端。学生端、鸿蒙端、原始配置、数据脚本、上传文件和编译产物未引入。工作台当前的课程概览由课程大脑组维护。

| 模块 | 页面 | 主要接口 |
|---|---|---|
| 课程管理与目录 | `/teacher/courses` | `/api/classes`、`/api/ai/course-catalog-draft` |
| 班级管理 | `/teacher/classes` | `/api/classes/{classId}/students` |
| 学生管理 | `/teacher/students` | `/api/teacher/students`、`/api/foundation` |
| 教学资源 | `/teacher/resources` | `/api/resources`、`/api/files/upload` |
| 知识图谱 | `/teacher/knowledge-graph` | `/api/knowledge/graph`、`/api/knowledge/nodes`、`/api/knowledge/edges` |

运行后可查看 [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) 和 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。

### 联合开发待办

四个评估模块已从原工程按需提取。默认构建不注册这些页面和接口。任务中心拟联合开发，旧页面和提交代码在评估组目录，课程组负责知识点与资料来源。任务主记录和发布服务的最终归属待三组确认。按 T6-1 任务书及课件第 7 页，发布每个任务必须关联至少一个知识点。联调时需与评估组确认任务类型、课程及班级标识、知识点 ID 列表和发布校验，再验证学生端能读取任务。旧任务和题库仍使用示例知识点，正式关联尚未接通。

### 模型能力

模型默认关闭，手工维护仍可使用。选择直连时，在启动后端的同一环境配置以下变量。密钥请由本机环境或密码管理器注入，勿放在前端、命令历史、截图和 Git 中。

| 变量 | 用途 |
|---|---|
| `AI_PROVIDER` | `direct` 使用兼容 Chat Completions 的服务，`dify` 显式使用 Dify，默认 `disabled` |
| `AI_BASE_URL` | 例如 `https://example.invalid/v1`，替换为服务商地址。后端追加 `/chat/completions`，仅 localhost 和 127.0.0.1 可使用 HTTP |
| `AI_MODEL` | 提供商的模型标识，需支持 system/user 消息、temperature、max_tokens 和非流式文本结果 |
| `AI_API_KEY` | 后端用作 Bearer 凭据。发生错误时不自动切换服务或重试 |

Dify 另配 `DIFY_BASE_URL` 和 `DIFY_API_KEY`，可分别用 `DIFY_KNOWLEDGE_GRAPH_WORKFLOW_KEY`、`DIFY_COURSE_CATALOG_WORKFLOW_KEY` 指定工作流。工作流需接收 `system_prompt` 以及 `course_context` 或 `catalog_context`，按提示词返回结构化文本。切换配置须重启后端。

**试用方法**　在空图谱点击「AI 生成图谱」，选择一份允许外发的材料。目录页可选择「从大纲导入」。支持 PPTX、可复制文字的 PDF（最多 150 页）、DOCX、UTF-8 TXT / MD。单文件上限 20 MB，正文含定位标记上限 24,000 字符。扫描件需另做 OCR。按页或非空文本段标记来源。目录发送正文，图谱另附课程名称。文件只在本次请求中解析，正式节点保存引用片段和位置。仅使用合成资料，避免敏感信息进入模型或演示库。

| 操作 | 本机教师端接口与行为 |
|---|---|
| 生成图谱预览 | `POST /api/ai/knowledge-graph-draft` 改用 multipart 表单 `courseId`、`file`。返回 `data.id` 和 `data.draft`。每个节点要有可核对的原句和页或段号，拒绝重复编码、错误端点和先修环 |
| 确认导入 | `POST /api/ai/knowledge-graph-draft/{id}/confirm?courseId=…` 按服务端预览一次性写入节点、父级和边。仅限空图谱，已有内容不覆盖。取消不写正式数据。预览仅驻留单进程内存，最多 64 份，有效 15 分钟，重启或被淘汰后需重新生成 |
| 读取图谱 | `GET /api/knowledge/graph?courseId=…` 需要课程 ID 和本机教师登录标识。节点的 `sourceLocation` 和 `sourceQuote` 用于核对初始来源。该接口尚未面向学生开放 |
| 生成目录 | `POST /api/ai/course-catalog-draft` 同样用 multipart。核对章节后追加为未发布内容 |

图谱仅做整批确认，原文存在不等于推断正确。资源页的「匹配」只按标题、描述和文件名匹配已有知识点，旧的 `knowledge-extract` 暂返回未开放。资源正文打标、视频时间段定位、资料版本和图谱增量合并仍待实现。自动化测试和本机演示使用模拟模型，外部供应商的兼容性、效果、费用与 Dify 工作流仍需分别验证。

## 验证

- 在 `frontend/` 运行 `npm test` 和 `npm run build`，检查路由、请求处理、用户状态、类型和生产构建。
- 在 `backend/` 运行 `mvn test`，检查接口范围、同课多班、文档解析、引用校验和导入。直连协议测试在回环地址启动临时 HTTP 服务，验证模型名、认证、禁用状态和限流处理，无需供应商凭据。
