# 课脉 CourseWeave

第 21 组 · 智慧课程 T6-1「课程大脑」教师端

实训讲解第 3 页指定《Python 编程与数据分析基础》。当前教师端按一门课、多个教学班组织，保留原有课程和教学班标识。任务书未要求数据库只能存一门课。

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

基础代码来自协作组提供的上学期工程，保留 Web 教师端和相应后端。学生端、鸿蒙端、原始配置、数据脚本、上传文件和编译产物未引入。工作台、教师账号和个人中心为公共功能。

| 模块 | 页面 | 主要接口 |
|---|---|---|
| 课程管理与目录 | `/teacher/courses` | `/api/classes`、`/api/ai/course-catalog-draft` |
| 班级管理 | `/teacher/classes` | `/api/classes/{classId}/students` |
| 学生管理 | `/teacher/students` | `/api/teacher/students`、`/api/foundation` |
| 教学资源 | `/teacher/resources` | `/api/resources`、`/api/files/upload` |
| 知识图谱 | `/teacher/knowledge-graph` | `/api/knowledge/graph`、`/api/knowledge/nodes`、`/api/knowledge/edges` |

运行后可查看 [Swagger UI](http://127.0.0.1:8080/swagger-ui/index.html) 和 [OpenAPI JSON](http://127.0.0.1:8080/v3/api-docs)。

### 联合开发待办

任务中心、题库组卷、成绩分析、互动答疑由评估组负责或联合开发。本仓库不注册这些页面和接口。按 T6-1 任务书及课件第 7 页，发布每个任务必须关联至少一个知识点。联调时需与评估组确认任务类型、课程及班级标识、知识点 ID 列表和发布校验，再验证学生端能读取任务。当前尚未接入。

### 模型能力

课程目录和图谱草稿保留模型调用入口，需单独配置。资源知识点推荐目前按标题、描述和文件名匹配，提取接口仅记录待处理状态。视频、PDF 内容分析和真实模型效果尚未验收。不要将密钥写入源码或提交到 Git。

## 验证

- 在 `frontend/` 运行 `npm test` 和 `npm run build`，检查路由、请求处理、用户状态、类型和生产构建。
- 在 `backend/` 运行 `mvn test`，检查接口范围、同课多班、课程信息持久化以及控制器与服务行为。
