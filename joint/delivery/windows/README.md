# Windows 演示包的构建和验收

[教师上手指南](README.html) 随包分发。此目录只存构建脚本和可公开的固定版本信息。发布前请核对软件分发许可和校方设备要求。

## 重新构建

1. 从联合版目录开始。按项目首页准备 JDK 21、Maven、Node 和 Python 3.11。将 backend/config/application-defaults.properties.example 原样复制为 backend/src/main/resources/application.properties。请用干净的工作目录，避免覆盖本机开发配置。分别在 backend 运行 mvn clean package，在 frontend 运行 npm ci 和 npm run build，不要带本机的 .env 配置。
2. 按 [dependencies.json](dependencies.json) 的 URL 将运行库和许可证放入外部缓存，保存为各键名。qwen.gguf 和 h2.jar 可直接使用已下载的文件。构建器核对 SHA-256，拒绝使用修改过的默认配置。包内包含 Zulu JRE 21、H2、CPython 嵌入版和应用。教师版另含模型、CPU 推理依赖和可选微软运行库安装程序。
3. 在联合版目录运行下方命令。输出写到仓库外的专用目录。任选一个压缩包提供给老师，附上先读我.html 和校验值。禁止将已经启动过的演示目录重新压包。

```sh
python3 -B delivery/windows/build.py /path/to/cache /path/to/qwen.gguf /path/to/h2.jar /path/to/output
```

## 数据、接口与范围

- 只绑定 127.0.0.1。18438 同时提供页面和 API，18402 用于本机模型，18400 用于可选的 Dify。默认不联网调用模型。Dify 首次下载容器需网络，已存在同名 Docker 项目时先核实归属。默认部署不需要 Docker、MySQL 或云模型密钥。
- portable 配置只允许 H2 文件库。空库从两份合成 SQL 及 accounts.json 初始化，再附加一份不计总评的列表作业。资料与演示口令保存在 data，不能直接作为真实班级服务或迁移到生产数据库。
- 课后补练复用课程答疑、备课预览和普通作业接口。普通作业不计入总评时 scoreComponent 传空字符串，试卷发布使用 counted。教师确认预览只生成待审记录，进入任务编辑页仍需单独发布。未增加对外业务接口。portable-ready 仅在演示配置下用于启动检测。
- 切换模型会改变批改依据的版本。旧建议和暂存在原模式中核对，避免直接套用。教师确认并发布后学生才能查看。文本分析不执行学生代码，分数须人工核对。

## 交付验收

在 macOS 用解压目录、包内 Java 应用、H2、网页、种子和权重运行，暂用宿主 JDK 和 Python 推理库。验证了从首次教师登录到一键评估、采用、暂存、同模式重启、教师确认、成绩发布和学生回读。示例得分 10/10，未计入总评。另测了 Windows 包内的补练预览逻辑。独立的 MySQL 与 Dify 环境验证了作业和试卷主观题、追问复评及补练。

**Windows x64 实机待验**　检查系统解压、START.cmd、运行库提示、CPU 模型加载、同模式重启、退出端口释放和 BASIC.cmd。另在有 Docker Desktop 与 WorkBuddy 的机器上检查可选入口、连接器授权、送审和撤销。若学校限制脚本执行，请交管理员审核。
