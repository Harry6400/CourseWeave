# 文枢 Windows 单机教师包

教师请看[上手指南](README.html)。解压后双击 START.cmd，浏览器先打开「启动教师演示」。可以跳过 AI，也可以用模型服务的 API Key，或连接已经发布的 Dify 应用。BASIC.cmd 跳过配置页。没有内置模型、API Key、教师口令或 Docker 镜像。

## 接入

- **模型 API**　Gemini 使用一把模型密钥。硅基流动或兼容 Chat Completions 的服务需要确认 API 根地址和模型名称。模型必须支持课程需要的中文和结构化输出。启动页只检查格式，第一次实际请求验证服务。
- **Dify 工作流**　填写服务 API 根地址和各应用独立的 Key。启动器请求已填应用的 /parameters，检查输入变量，未填场景关闭。调用 Dify 有两种聊天模式，chat.yml 为 Chatflow，另支持带 system_prompt 和 chat_context 的 Workflow。其他六个场景均为 Workflow。参见 [Dify 官方接入指南](https://docs.dify.ai/en/api-reference/guides/get-started)。
- Dify 文件夹内是七份可选 DSL。导入后在 Dify 的环境变量设置 GEMINI_API_KEY 并发布。在文枢填写应用密钥。已有兼容应用可以直接连接。只演示作业初评时填 homework 即可，补练还需 chat。输入检查通过不保证实际推理的额度、模型及输出格式。
- 仅绑定 127.0.0.1，启动页使用随机端口和单次地址，成功后关闭，课程使用 18438。启动器不把密钥写入配置或命令行，向本次 Java 进程传入环境变量。远端要求 HTTPS。应用访问外部服务前核实课程数据授权和计费。不要转发运行过的目录。
- 仅单机演示。空 H2 文件库从合成数据初始化，密码首次随机生成，保存在 data。切换服务可能使旧建议显示为旧版本。无需 AI 时仍可人工评分和发布。

## 与 smart-course 的数据关系

对照 ideology-s/smart-course 的 ffa6841，01-schema.sql、02-python.sql、03-demo.sql 和 accounts.json 保持原样。联合版另外提供 04-teaching.sql，保存教师备课、预览、审阅和反馈等记录。便携版通过 JPA 建本机表并额外生成一项「边界测试 · 列表正数求和」及一份待批改的合成文字提交，score_component 为空，不计总评。不会同步其他演示环境中的后续操作。

| 项目 | 原始演示数据 | 新解压的教师包 |
|---|---:|---:|
| 课程 / 班级 / 学生 | 1 / 2 / 61 | 1 / 2 / 61 |
| 章节 / 知识点 / 关系 | 14 / 128 / 255 | 14 / 128 / 255 |
| 题目 / 试卷 | 306 / 2 | 306 / 2 |
| 任务 / 作业提交 / 考试记录 | 9 / 118 / 87 | 10 / 119 / 87 |

## 构建与检查

1. 以 joint 为工作目录。使用 JDK 21、Maven、Node 和 Python 3.11。在干净工作目录将 backend/config/application-defaults.properties.example 原样复制为 backend/src/main/resources/application.properties。不要覆盖个人配置。在 backend 运行 mvn clean package，在 frontend 运行 npm ci 和 npm run build，不带私有 .env 文件。
2. 按 [dependencies.json](dependencies.json) 中的地址准备 jdk.zip（Zulu JRE 21 x64）和 python.zip（CPython 嵌入版 x64），放在外部缓存。另准备 H2 2.4.240。构建器核对三项 SHA-256，校验配置及 ZIP 完整性。
3. 在 joint 运行下方命令。输出到仓库外的空目录，交付原始 ZIP、先读我.html 和 SHA256SUMS.txt。

```sh
(cd delivery/windows && python3 -B -m unittest test_connect)
python3 -B delivery/windows/build.py /path/to/cache /path/to/h2.jar /path/to/output
```

## 验收范围

macOS 上使用隔离 Wine、包内 Windows CPython 与 Java，测试 CMD、中文路径、首次开库、教师登录、Dify 字段误配拦截、真实初评和补练、教师确认发布、学生回读、退出及重启。浏览器通过宿主机无窗口 Chromium 访问。另使用现有本机 HTTP 服务验证模型 API 分支，用 Windows 版 MCP 进程验证授权和预览。未使用付费云密钥。原生 Windows、学校终端限制、实际云服务和 Windows WorkBuddy 桌面客户端需另验。
