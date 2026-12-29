# 文枢 Windows 单机教师版

[下载与课堂操作](../../../README.md) · [随包图文说明](README.html) · [可选的 WorkBuddy 组卷](../../cli/README.md)

## 课程负责人准备一次

1. 在 [Dify 工作室](https://cloud.dify.ai/apps) 中导入 ZIP 内的 `Wenshu/Dify/teaching.yml` 或[同版本模板](teaching.yml)。选择「文枢教学助手」工作流，填写保密环境变量 `GEMINI_API_KEY`。按课程授权选用可用的模型和额度，先用合成作业试运行，再发布。服务可能计费。
2. 打开该应用的「访问 API → API 密钥」，创建可单独撤销的应用密钥，私下交给获准使用的教师。不要分享供应商密钥，也不要写进 ZIP 或仓库。参考 [Dify API 指南](https://docs.dify.ai/en/api-reference/guides/get-started)。
3. 教师双击 START.cmd 直接进入作业，在「连接 AI」填这一个应用密钥。其他 Dify 应用、个人模型密钥和旧的单场景批改密钥无法直接替代。校内自建服务由管理员提前设置 `WENSHU_DIFY_URL`，默认使用 `https://api.dify.ai/v1`。地址须以 /v1 结尾，除本机回环外只允许 HTTPS。

教学助手用同一条 Workflow 接受 `system_prompt` 和 `chat_context` 两个文本输入。批改、补练等功能由文枢分别组织任务要求、校验结果。连接时只核对应用可用性和输入字段，生成失败还应检查发布版本、模型和额度。优先用示例文字作答，便携版不向此工作流直接传附件。工作流处理的内容会发至 Dify 和模型提供方，请使用演示数据。

服务仅监听 127.0.0.1 的 18438 端口。启动地址一次有效，过期后用启动窗口中的账号和密码登录。教师在本机连接后，本次单机演示共用该服务。密钥仅保存在服务内存中，断开或停止服务即清除。首次运行随机生成本机演示密码，资料与进度保存在 data。不要转发使用过的目录。

## 与 smart-course 的数据关系

以 [smart-course 的 ffa6841](https://github.com/ideology-s/smart-course/tree/ffa68416a02cf5af1738dd8abd7bea199339efc1) 为基线。按原始合成数据和已筛选的课堂内容重新建库。保留复合键、左连接、一对多匹配、结果核验四个知识点和两条先修关系，新增一道订单退款简答题、两套练习、两个班共四次课。课次从首次启动次日排起。「列表正数求和」含两份待批改作答，不计入总评。未带入联调记录、临时评分、助手会话或运行过的数据库。

| 项目 | 原始演示数据 | 新解压的教师包 |
|---|---:|---:|
| 课程 / 班级 / 学生 | 1 / 2 / 61 | 1 / 2 / 61 |
| 章节 / 知识点 / 关系 | 14 / 128 / 255 | 14 / 132 / 257 |
| 题目 / 试卷 | 306 / 2 | 307 / 4 |
| 任务 / 作业提交 / 考试记录 | 9 / 118 / 87 | 10 / 120 / 87 |

## 构建与检查

1. 以 joint 为工作目录。使用 JDK 21、Maven、Node 和 Python 3.11。在干净工作目录将 backend/config/application-defaults.properties.example 原样复制为 backend/src/main/resources/application.properties。不要覆盖个人配置。在 backend 运行 mvn clean package，在 frontend 运行 npm ci 和 npm run build，不带私有 .env 文件。
2. 按 [dependencies.json](dependencies.json) 中的地址准备 jdk.zip（Zulu JRE 21 x64）和 python.zip（CPython 嵌入版 x64），放在外部缓存。另准备 H2 2.4.240。构建器核对三项 SHA-256，校验配置及 ZIP 完整性。
3. 在 joint 运行下方命令。输出到仓库外的空目录，交付原始 ZIP、先读我.html 和 SHA256SUMS.txt。

```sh
(cd delivery/windows && python3 -B -m unittest test_delivery)
python3 -B delivery/windows/build.py /path/to/cache /path/to/h2.jar /path/to/output
```

## 验收范围

macOS 上使用 Wine 运行 Windows CMD、包内 CPython 和 Java。已测试首次开库、自动进入作业、Dify 字段校验、文字初评、生成补练和手动登录。使用本机已发布的兼容 Dify 工作流进行推理，随包模板已检查导入。原生 Windows、学校终端限制、云端模型额度和 Windows WorkBuddy 客户端仍需在目标环境验证。
