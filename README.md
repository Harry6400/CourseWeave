# 文枢 CourseWeave · 智慧课程平台联合版
**在熟悉的 AI 助手里备课，在文枢里核对、送审和发布。** 教师可以通过 [文枢 CLI](joint/cli/README.md) 和配套 [wenshu-teacher Skill](joint/cli/skills/wenshu-teacher/SKILL.md)，一次为多个教学班准备练习，逐班查看题目与答案。

联合版 1.9 · Python 编程与数据分析基础

基于 [smart-course（ffa6841）](https://github.com/ideology-s/smart-course/tree/ffa68416a02cf5af1738dd8abd7bea199339efc1) 整合的第 21 组「课程大脑」教师端与单课联合版。**当前开发、联调、构建与演示唯一有效目录为 [`joint/`](joint/README.md)**，开始协作前请先阅读 [仓库规则](AGENTS.md) 与 [联合版维护规则](joint/AGENTS.md)。

[完整部署与运行手册](joint/README.md) · [API 接口文档](joint/docs/API接口文档.md) · [课程大脑联调](joint/docs/课程大脑联调.md) · [OpenAPI](joint/delivery/openapi.json) · [教学 AI 部署与验收](joint/delivery/教学AI.md) · [Windows 教师包](joint/delivery/windows/README.md) · [CLI 与 MCP](joint/cli/README.md)

## 用 WorkBuddy 给两个班备课

> 用文枢给演示 01 班和 02 班备课。从随包的 practice.csv 各选两题，每班 10 分、15 分钟，尽量不重题。把两班结果和教师预览入口并列给我。只预览，不送审、不发布。

教师只需说清班级、题源和要求。**CLI** 负责查询课程、校验题源、组卷和返回预览。**Skill** 告诉助手怎样核对班级、比较结果、处理授权不足，以及何时停下来等教师决定。支持 **MCP** 的桌面助手也能通过 [本地连接器](joint/cli/agent.py) 使用文枢工具。

### 一次实际运行

在 macOS 上，WorkBuddy AI 5.13.4 收到上述任务和便携版目录后，自动选用了 `wenshu-teacher`。对话中没有指定技能名，也没有提供内部班级 ID 或命令。助手查到两个教学班，调用 `wenshu.py quiz`，返回一个包含两份练习的教师预览。

| 合成教学班 | 选题 | 总分 | 限时 | 跨班重题 |
|---|---|---:|---:|---:|
| 演示 01 班 | 空列表、字符串切片 | 10 分 | 15 分钟 | 0 |
| 演示 02 班 | 单元素元组、字典缺省值 | 10 分 | 15 分钟 | 0 |

教师端读回了四道题及解析，送审记录为 0，没有向学生发布。助手还指出，两个班下次课都涉及多表连接，而[示例题源](joint/cli/示例/课前两问.csv)考查 Python 基础。若要用于下节课，请换用匹配教学目标的题源。这次验证的是指定题源的双班组卷，未根据个人答卷选题。

### 如何试用

1. 启动[联合版](joint/README.md)，在教师头像菜单打开「外部 Agent」，下载并解压 CLI 包。教师本人用「辅助备课」权限登录 CLI，密钥只在终端提示处输入。
2. 将包内 `skills/wenshu-teacher` 文件夹导入助手，按 [WorkBuddy 接入说明](joint/cli/README.md#教师配套-skill) 新建任务。使用便携版时，告诉助手本机 CLI 目录，避免连到其他课程环境。
3. 打开返回的教师预览，核对班级、选题、分值与解析。送审、保存试卷草稿、向学生发布分别操作。

**权限由文枢服务端校验。** 安装技能不会增加权限。扩展操作默认关闭，教师可以逐项授权。发布、改分和删除需要教师逐次确认。遇到超时可按原请求编号查回执，`PENDING` 表示仍在等待决定。

## 1  仓库结构与边界

平台围绕一门《Python 编程与数据分析基础》课程组织多教学班：教师管理课程目录、备课日程、知识图谱、教学资源、题库组卷、课堂练习、作业与考试批改及学情证据；学生端与评估基线沿用原有契约。关闭 AI 后，规则组卷、客观题判分、人工批改、本地构图与统计均可用。

| 目录 | 说明 |
|---|---|
| [`joint/backend`](joint/backend) · [`joint/frontend`](joint/frontend) | 联合版 Spring Boot 后端与 Vue 3 Web 端（唯一维护目录） |
| [`joint/delivery/database`](joint/delivery/database) | 建库脚本（`01`～`04`）、Python 题库与合成演示数据初始化工具 |
| [`joint/delivery/windows`](joint/delivery/windows/README.md) | Windows 单机教师版构建器、启动器与离线自检 |
| [`joint/delivery/openapi.json`](joint/delivery/openapi.json) | 可导入接口客户端的 OpenAPI 规范（主应用共 208 条路径、249 个操作） |
| [`joint/cli`](joint/cli/README.md) | 命令行、MCP 连接器、[教师 Skill](joint/cli/skills/wenshu-teacher/SKILL.md) 与测试 |
| [`joint/docs`](joint/docs/API接口文档.md) | 接口文档、联调说明、子项目二对接说明、实测回归记录与批改样例 |
| [`joint/frontend_honmors_second`](joint/frontend_honmors_second) | 继承自基线的独立鸿蒙工程，不参与本次 Web 构建 |
| `backend/`、`frontend/`、`scripts/`（仓库根级） | 早期分组开发历史归档，**已停用，仅供回查**，请勿在根目录运行或开发 |

| 依赖或路径 | 版本与要求 |
|---|---|
| 后端（`joint/backend`） | Spring Boot 4.1.0，Java 目标版本 17，建议使用 JDK 21；已附 Maven Wrapper |
| 前端（`joint/frontend`） | Vue 3、TypeScript、Element Plus、Vite 8；建议 Node 22.16+ 与 npm 11 |
| 数据库（`joint/delivery/database`） | MySQL 8.0 / 8.4（`utf8mb4`、`Asia/Shanghai`）；初始化需 Python 3.10+、PyMySQL、cryptography、bcrypt |
| 测试样例 | 后端测试依赖 [`joint/docs/TASK-07/samples`](joint/docs/TASK-07/samples) 与 `joint/delivery/gateway/templates.json`，请保留相对路径 |

## 2  快速演示：Windows 教师单机版

教师演示使用课程负责人提供的 `Wenshu-Windows-x64.zip` 与配套说明（不含本机模型与原始模型密钥；带限时课程授权的包请勿转发）：

1. 右键 ZIP 选择「全部解压」，进入 `Wenshu` 目录双击 **`START.cmd`**，保持终端窗口开启，浏览器自动进入「边界测试 · 列表正数求和」。无需安装 Java、Node 或数据库。
2. 先对比学生 01 号和 03 号对负数的处理，可直接人工评分写评语，或待右上角显示「AI 已连接」后点击 **一键评估**、追问复评并核对建议分（确认评分与发布成绩由教师手动操作，此练习不计入总评）。
3. 在「知识图谱 → 3D 知识球」搜索「左连接」或试用课件构图；在「备课中心」查看课次日程、教学便签、课堂反馈与补讲对照；在「批量批改与统计 · 补练」体验 AI 生成补练。
4. 结束时在启动窗口按回车退出，本机进度自动保留在 `data/` 中。若未自动跳转，可用窗口内的本次地址或教师 `demoTeacher`、学生 `demo01` 与窗口显示的本机口令登录。

## 3  开发与学生端联调启动

以下所有命令均以 **`joint/`** 为工作目录。详细参数、Docker MySQL 示例及存量库升级步骤见 [完整部署与运行手册](joint/README.md) 与 [迁移与回滚说明](joint/delivery/database/迁移与回滚.md)。

### 3.1 初始化演示数据库

使用独立空库（`init.py` 会一并建立 `01-schema.sql`～`04-teaching.sql`；若已有旧版联合库，请先备份并仅增量执行 `04-teaching.sql`，切勿重跑初始化覆盖）：

```sh
cd joint
python3 delivery/database/init.py --port 3307 --database smart_course_demo --user root --demo
```

### 3.2 启动后端与前端

开发与联调可任选以下两种方式之一：

- **双终端方式（推荐用于学生端联调）**
  - 后端（`joint/backend`）：首次先复制 `config/application-defaults.properties.example` 为 `src/main/resources/application.properties`，设置 `SMART_COURSE_DB_URL`、`SMART_COURSE_DB_USERNAME`、`SMART_COURSE_DB_PASSWORD`、`SMART_COURSE_CATALOG_EDITORS=41001` 等环境变量后执行 `./mvnw package && java -jar target/backend-0.0.1-SNAPSHOT.jar`（Windows 用 `.\mvnw.cmd`）。启动后可访问 `http://127.0.0.1:8080/swagger-ui/index.html` 与 `/v3/api-docs`。
  - 前端（`joint/frontend`）：执行 `npm ci --no-audit --no-fund && npm run dev -- --host 127.0.0.1 --port 5173 --strictPort`，访问 `http://127.0.0.1:5173`（Vite 自动将 `/api` 与 `/uploads` 代理至本机 `8080`，可通过 `COURSE_PROXY` 指定后端地址）。
- **单脚本本机预览**：数据库与前后端构建完成后，在 `joint/` 运行 `python3 delivery/teacher.py`（默认监听前端 `15438`、后端 `18138`）。

## 4  教师端核心能力与跨组契约

- **课程大脑与备课工作台**：单课多班教学日程、调课与资料换版影响预览、教学便签与备课审阅交接。
- **人机协同课件构图**：支持 PPTX / PDF / DOCX / Markdown 本地提取与 DeepSeek Flash 增量构图，逐条核对原文出处，对疑似代码变量名自动初筛提示并默认取消勾选，支持课程出处共享与分页撤回。
- **统一教学证据板与过程诊断题**：汇总本班已确认作业与考试掌握度证据（明确提示人工已确认但未关联知识点的作业份数），支持反例验题、课堂过程诊断与补讲前后对照。
- **学生端契约冻结**：相对接收基线 `ffa6841` 完整保留原有 **167 条路径、205 个操作**（含全部 14 条 `/api/student/*` 接口与既有 DTO，无删除、无破坏性改动），教师端与课堂练习共新增 41 条路径、44 个操作，运行时主应用共计 **208 条路径、249 个操作**。

## 5  教学 AI、隐私边界与验证

Mac 与 Windows 统一复用服务端教学 AI 路由（`DeepSeek Flash`），师生端不收集模型凭证、不提供模型切换，所有 AI 输出须由教师人工核对，禁止默认发布或自动确认成绩。

| 环境变量 | 说明 |
|---|---|
| `WENSHU_AI_PROVIDER` | `course`（默认）、`school` 或 `off`；不可用时不静默切换供应商 |
| `WENSHU_DEEPSEEK_API_KEY` | 课程服务 DeepSeek 密钥，仅由受控后端运行时注入，禁止写入源码、前端包或日志 |
| `WENSHU_SCHOOL_DIFY_KEY` / `WENSHU_DIFY_URL` | 可选学校 Dify 应用配置（仅 `WENSHU_AI_PROVIDER=school` 时使用） |
| `SMART_COURSE_MAIL_ENABLED` / `SMART_COURSE_DDL` | 默认分别为 `false` 与 `validate` |

**本地回归命令（从仓库根目录执行，不消耗模型额度）**

```sh
# 教师 CLI 与 MCP 工具测试
(cd joint/cli && python3 -B -m unittest discover -s tests)

# 后端单测与打包（独立 H2）
(cd joint/backend && ./mvnw test && ./mvnw package)

# 前端单测与生产构建
(cd joint/frontend && npm test -- --maxWorkers=3 && npm run build)

# 课程网关模板校验与 Windows 打包器自检
(cd joint/delivery/gateway && node --test)
(cd joint/delivery/windows && python3 -B -m unittest test_delivery)
```

## 6  联调与验收资料

| 文档 | 用途 |
|---|---|
| [联合版部署与运行手册](joint/README.md) | PowerShell / Docker / MySQL 完整安装步骤、演示账号与常见问题排查 |
| [API 接口文档](joint/docs/API接口文档.md) | 208 条路径、249 个操作的完整接口说明与附录 D 索引 |
| [课程大脑联调说明](joint/docs/课程大脑联调.md) | 身份边界、错误码约定、新增教师/课堂练习接口与跨组核对方法 |
| [OpenAPI 规范](joint/delivery/openapi.json) | 可直接导入 Postman / Apifox / Swagger 的接口定义 |
| [子项目二数据对接说明](joint/docs/子项目二数据对接说明.md) | 评估与学情侧只读聚合接口契约 |
| [教学 AI 部署与验收](joint/delivery/教学AI.md) | 九场景实测记录、用量限制与无代理 Windows 复测结论 |
| [并发与 AI 实测回归](joint/docs/并发与AI实测回归.md) | 隔离合成库并发与 DeepSeek Flash 九场景回归记录 |
| [TASK-08 最终验收报告](joint/docs/TASK-08/TASK-08-最终验收报告.md) | 基线阶段集成测试与验收留档 |
