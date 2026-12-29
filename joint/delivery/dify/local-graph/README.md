# 教师本机演示指南

日常操作在文枢网页完成。Dify 在后台运行，教师无需逐个创建应用、填七把密钥或登录另一个网页。这套配置只启动工作流所需的服务，没有 Dify 可视化编辑器。需要改画布时，用文末命令导出 DSL，到独立的 Dify 环境中导入。

Windows 已收到教师包时，直接按[教师指南](../../windows/README.html)运行。双击 START.cmd 并选择「Dify 工作流」，填入已发布应用的服务地址和对应的应用密钥。以下为开发者可选的本机部署，Windows 教师包不包含本机模型。

## 第一次准备

以下命令均从仓库根目录运行，使用同一个 Python 环境。建议由负责部署的同学先准备好数据库、构建产物和模型。已实测 macOS、Docker Desktop、JDK 21、Node 24、Python 3.11。Windows 的 Python 启动入口尚未做整机测试。

1. 按[项目说明第 1 至 2 节](../../../README.md)准备 MySQL 8 和演示库。新库使用 --demo，自己设演示密码。已有库先按迁移说明处理，切勿重跑初始化。沿用第 3 节设置的 SMART_COURSE_DB_URL、SMART_COURSE_DB_USERNAME 和有目录维护权的教师编号 SMART_COURSE_CATALOG_EDITORS。登录数据库的密码与网页登录密码分别设置。
2. 第一次从源码运行，按第 3 节复制缺失的 application.properties，执行 Maven package，前端执行 npm ci 和 npm run build。已有 jar、dist 和前端依赖可跳过。下方启动器会接管 Java 和网页启动，旧的开发服务器请先退出。
3. 若使用本地 AI，启动 Docker Desktop，安装 llama-cpp-python==0.3.16。准备合法取得的 Qwen3-4B-Instruct-2507 GGUF 权重。权重、Docker 镜像和环境密码不在仓库中。首次拉取镜像、安装依赖需要联网，推理不需要付费 API。请保证容器能通过 host.docker.internal 访问宿主机的 18402。Linux 原生 Docker 网络未经验证，不要将推理端口暴露到公网。

## 老师每次使用

保留上面的数据库环境变量。新开终端时可先按以下示例设置，示例仅适用于本地演示库，须替换实际端口、库名及业务账号。macOS / Linux 用 export，PowerShell 用项目说明第 3 节的写法。

```sh
export SMART_COURSE_DB_URL='jdbc:mysql://127.0.0.1:3307/smart_course_demo?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai'
export SMART_COURSE_DB_USERNAME=app
export SMART_COURSE_CATALOG_EDITORS=41001
python3 delivery/teacher.py --model "/本机路径/qwen.gguf"
```

若未设置 SMART_COURSE_DB_PASSWORD，启动器会在本次终端隐藏输入。出现网页地址后打开 [教学便签](http://127.0.0.1:15438/teacher/assistant?tab=notes)。使用 demoTeacher 或 demo61 和建库时设置的密码。想同时看两端可用普通窗口和隐私窗口。按 Ctrl+C 关闭本次前端、后端和推理进程。Dify 容器可继续使用，或运行下方 stop 命令停机，数据库和文件卷会保留。

- 只检查构建产物、端口和依赖可加 --check。检查不会登录数据库或发起推理。
- 不带 --model 运行 python3 delivery/teacher.py 即为关闭模型的课堂模式。规则组卷、统计和人工批改可用，WorkBuddy 另行授权。
- 第一次启动 AI 自动建立专用 Docker 项目 wenshu-local-ai，初始化本地账号、发布工作流。重复执行保留已有应用，工作流更新不会覆盖已有应用。凭据在用户目录 .wenshu-local-ai，需和 Docker 专用卷配套保管。不要复制给其他人、提交到仓库或删卷重装。

## 五分钟体验

| 想验证什么 | 在文枢里怎么操作 | 看什么结果 |
|---|---|---|
| 学生报告分析和答疑 | 学生进入 AI 助理，点「用 AI 分析」，再试问切片问题 | 核对完成数、计入报告数和均分。学生端分析只取本班摘要，代码示例需自行验证 |
| 教师学习建议 | 教学便签 → 分析学生学情 → 点学生姓名 → 学习建议 → 生成推荐或重新生成 | 核对关联任务、成绩和知识点。建议按当前使用者单独保存 |
| 从课件补图 | 教学便签 → 从课件构图 → 选材料 → Dify 工作流 → 开始 AI 提取 | 查看节点、关系和原文，教师核实后再保存。已有内容可能匹配到旧节点 |
| 课程目录 | 课程建设 → 课程目录 → 从大纲导入 → 生成目录 | 对照编号看章、节和父级，确认追加前可以退出 |
| AI 选题 | 教学便签 → AI 组卷 → 填入小测参数 → 生成试卷 | 需要自有题库中有两道中等单选。不足时先复制公共题或调整条件。生成会写入试卷库，发布考试另行操作 |
| 作业与主观题初评 | 任务中心 → 选择未定稿的作业或考试 → 批改 → 一键评估 | 核对每条引文、评分依据和建议分。缺证据、任务锁定或超时请人工处理。不要据此直接发布 |
| 课后补练 | 批量批改与统计 · 补练 → AI 生成补练 → 带到任务编辑页 | 复用课程答疑工作流，只发送知识点和练习目标。教师可改题，不自动发布 |
| WorkBuddy 分班组卷 | 参见[桌面接入](../../../cli/README.md) | 通过独立课程授权预览。无需 Dify，助手无发布权 |

## 运行维护

```sh
python3 delivery/dify/local-graph/setup_local.py stop
python3 delivery/dify/local-graph/workflows.py ./wenshu-dsl-export
```

第二行只在需要导入其他 Dify 时执行，目录须不存在。若分开调试，先运行 setup_local.py install，另开终端运行 model.py 加 GGUF 文件路径，再运行 setup_local.py check。检查会访问模型和七个应用的输入参数，端到端验收还要在页面发起真实请求。工作流读取 system_prompt 和场景文本，组装请求后调用本机 Qwen，解析结果返回 Java 校验。答疑支持新的 SMART_COURSE_DIFY_CHAT_WORKFLOW_KEY，未配置时沿用可用的旧 Chat App 配置。

- Java 18138、Web 15438、Dify 18400、模型 18402 均为回环服务。有别的实例使用这些端口时请先辨认服务。仅面向单人教学演示，不作为校园网多人生产部署。不要在已使用同名 Docker 项目的机器上重复建栈。
- 现场用短文本。模型串行处理请求，并发时可能需要稍后再试。文件只处理可提取文本，关闭了批改的 Dify 原文件上传。扫描件需先做文字识别。
- 课件构图选择「本地提取」可在模型故障时继续核对。选 Dify 时以预览中的实际来源为准。成绩和批改始终由教师核对。小模型可能漏掉细节或编造解释，即使原文引用能定位，也不能证明评语正确。
