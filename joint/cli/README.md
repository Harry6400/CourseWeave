# 文枢 CLI · 单课程联合版

Python 3.10 或以上。从本目录运行。已有旧工具、离线练习和连接器可继续用于原环境。联合版默认连接回环地址 18138，教师网页 15438。用 WENSHU_BASE_URL 和 WENSHU_WEB_PORT 切换到别的本机端口。切库后需要重新授权并重新生成预览。

## Agent 桌面接入

可选的 Agent 包括 WorkBuddy、豆包工作、Kimi Code、DSH 等。课程实测与演示仅使用 WorkBuddy，其他客户端需核对本地 MCP（stdio）支持情况。

1. 打开教师头像菜单 → 外部 Agent。悬停「复制安装说明」可预览并选取文字，点击复制全文交给助手。也可点「复制安装命令」，保持文枢运行，在同一台电脑的终端执行。安装到用户目录后，将输出的 wenshu 配置添加到 Agent 的本地 MCP 连接器。升级后请更新连接器路径。手动安装可下载 ZIP 并完整解压至固定目录，运行 `python3 -B agent.py config` 获取配置。
2. 在教师端新建密钥。查日程选基础只读，提交预览选辅助备课。基于班级学情自主命题选智能教学，按人分析选深度分析。完整密钥只出现一次。运行安装器输出的 login 命令（手动解压时在 CLI 目录运行 `python3 -B wenshu.py login`），亲自在终端提示处输入。Windows 包内可直接双击 AGENT.cmd。不要把密钥发给助手或写进命令行。
3. 运行安装器输出的 status 命令（手动解压时用 `python3 -B wenshu.py status`）核对连接。关闭配置终端后，Agent 会按需调用同一用户的 CLI。需要保留文枢教学服务。Windows 按当前用户用 DPAPI 加密，macOS 和 Linux 保存在本人家目录 .wenshu 下，目录权限 0700，文件权限 0600。按本机服务端口分开保存。环境变量 WENSHU_API_KEY 和兼容的 WENSHU_TOKEN 优先。
4. 在 Agent 中启用工具，按实际班号尝试下方请求。默认提供脱敏练习样例，基础只读可查课表、图谱和资源目录。只有教师能送审或发布。

> 请只使用 wenshu。先查未来两周课次和预选题源，用返回的 requestId 给 700、701 两班各出 2 题，每班 10 分，限时 15 分钟。返回重题数和教师预览链接，不送审、不发布。

在批改页选择「批量批改与统计 · 补练」，调整知识点与目标，点「复制给 Agent」。请助手调用 preview_practice 生成补练。教师在预览页送审后，可以带回任务编辑页，核对复测和班级再自行发布。此工具不读取学生作答。

教师打开链接后可核对来源、题面与答案。保留 lesson_agenda、prepared_plans、preview_quizzes、draft_status、preview_practice，新增 course_map、learning_evidence、preview_paper。助手无需持有登录口令和 API 密钥。课次、班号和预选摘要会进入外部助手上下文，只用已获准材料。实际选题、分值和去重由文枢工具完成。运行 `python3 -B wenshu.py logout` 移除本机凭据。教师可在头像菜单里停用、恢复或撤销密钥。可选 1 小时、24 小时、7 天或长期。长期密钥的预览自最后提交起有效七天。旧的短期凭据仍按原到期时间处理。

## 自主备课

> 只用文枢，帮我看演示 01 班最近三次课和下节课，结合考试、作业、课堂反馈和图谱，判断哪些问题值得补讲。核对历史题，给下节课出两道单选和一道手写代码题，10 分钟共 10 分。附答案、解析、依据和独立复测，放到教师预览，不发布。

- course_map 查班号和课次，传 classId 限定班级、nodeId 查相邻关系。learning_evidence 的 resources 查资源目录。老版密钥保持原权限，重建后可访问新接口。
- 智能教学须选班。class 查班级汇总，nodeId 查逐题得分，taskId 筛选考试。history 查历史题干，bank 查题库题干。每页 30 条，按 more 翻页。区分考核时间和课次，不能把历史考试说成上一节课的反馈。
- 深度分析另开放 roster 与 student。个人查询需要 studentId，按 nodeId 可读已评分考试答卷。作业仅返回已提交文本，不读取附件。个性化补练用 preview_practice 生成，教师自行决定如何发放，不把个人记录写进全班题面。仅在确有授权时向外部助手开放这些内容。
- preview_paper 生成 1 至 20 道单选与简答题。手写代码按简答题由教师评分，不自动运行代码。检查本卷内及可读取历史试卷的同题干，不保证语义去重。教师进入备课中心 → 备课审阅 → 刷新预览，核对答案与解析后整批送审、存为试卷草稿、复核。仍由教师决定是否发布。
- 头像 → 外部 Agent 可查看最近 20 次成功调用。停用或撤销后未确认预览失效。任何等级均无权自动发布或修改成绩。

也可在终端运行 `python3 -B wenshu.py evidence class --class-id 700 --node-id 47` 或 `python3 -B wenshu.py preview-paper 练习.json`。后者采用 preview_paper 入参，必填 classId、title、minutes、rationale、probe 和 questions。每题包含 type（SINGLE 或 SHORT）、stem、options、answer、analysis、points 和 nodeId。

## 通用 CLI 与 stdio

1. 按上文登录 CLI。不要把 API 密钥放入源文件、项目配置或命令历史。
2. 用 `python3 -B wenshu.py context` 核对班级与图谱，或用 `python3 -B wenshu.py --help` 查看本地盘点、比较、录题和组卷命令。context 含 topicInput=names 时，预选题源的知识点栏须用本课已确认的唯一名称，不能复用旧库编号。旧材料中的节点 4 可能是左连接，在新库却是切片。
3. 教师先检查下方题源。示例需要“复合键、左连接、一对多匹配、结果核验”四个正式点，未建立时请先审阅课件，或使用与本课已有点相符的题源。原示例目录下含编号的题源只供原离线环境。
4. 生成本地连接器。命令不安装宿主，不上传文件，输出目录须不存在。

```sh
python3 -B 生成连接器.py --allow-drafts --question-file 示例/联合版练习.csv
python3 -B wenshu.py mcp --allow-drafts --question-file 示例/联合版练习.csv
```

第二行是 stdio 服务，供 MCP 宿主调用。用生成器可把题源指纹固定在连接器中。调用顺序为 course_context、prepared_plans、preview_quizzes。示例参数为两个开放班的 classIds、count=2、total=10、minutes=15、title 和预选题源 requestId。学生名单、答案与成绩不通过授权读取。外部助手返回教师链接，由教师在网页核对题面、来源及答案，确认送审后才有回执。另选“存为试卷草稿”才写题库和试卷，发布始终在原任务流程操作。draft_status 仅回读本授权的回执。

## 终端直接发起预览

以下两种方式任选其一。stage 接受 1 到 10 份已有的本地方案 JSON。quiz 使用本次预选的 CSV 题源为同一门课的两个教学班生成预览。请按 context 返回的班号和实际知识点替换示例值。

```sh
python3 -B wenshu.py stage one.json two.json
python3 -B wenshu.py quiz --question-file 示例/联合版练习.csv --class-id 700 --class-id 701 --count 2 --total 10 --minutes 15 --title '订单核对 · 双班课堂练习'
```

需在教师网页选择辅助备课或以上权限。打开返回的链接核对各班题目、答案与分值，确认整批送审后在备课审阅查看回执。不要转发带批次信息的链接。命令行和 MCP 使用同一套预览及教师确认流程，MCP 的 stdio 验证不代表特定宿主已完成接入。

本服务 canDraft=false，旧版 submit --send、batch --send 直写入口不可用。使用 [网页确认协议](../docs/课程大脑联调.md)。停用或撤销请在「外部 Agent」页操作。离线自测运行 `python3 -B -m unittest discover -s tests`。
