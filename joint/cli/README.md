# 文枢 CLI · 单课程联合版

Python 3.10 或以上。从本目录运行。已有旧工具、离线练习和连接器可继续用于原环境。联合版默认连接回环地址 18138，教师网页 15438。用 WENSHU_BASE_URL 和 WENSHU_WEB_PORT 切换到别的本机端口。切库后需要重新授权并重新生成预览。

## WorkBuddy 桌面接入

macOS WorkBuddy 已验证分班组卷。macOS 和 Linux 使用本机 Unix socket。Windows 便携包双击 WORKBUDDY.cmd，连接器配置和授权提示会在同一窗口显示。Windows 通过回环端口连接，临时会话信息在当前用户的 LOCALAPPDATA/Wenshu 下，原生客户端联调待验证。教师先启动课程服务。若使用开发端口，须在运行 connect 的同一终端设置 WENSHU_BASE_URL=http://127.0.0.1:8080 与 WENSHU_WEB_PORT=5173。

1. 首次在本目录运行 `python3 -B workbuddy.py config`。将输出的 JSON 放进 WorkBuddy 的「连接器 → 自定义连接器 → 添加 MCP」配置，保存后回到列表信任并启用 wenshu。换电脑、换 Python 环境或移动项目后重新生成。输出只含启动程序和路径。
2. 打开「备课中心 → 教学便签 → WorkBuddy 组卷」。选「允许提交预览」，创建短期授权码。只查日程时保持只读即可。
3. 在本目录运行 `python3 -B workbuddy.py connect --questions 示例/课前两问.csv`。授权码只在终端提示处粘贴，不发到聊天、不写进 MCP 配置。初始题源使用演示库已有的列表、切片、元组和字典。课上添加了订单与退款四个知识点后也可选 示例/联合版练习.csv。只读时可省略 --questions 和题源路径。
4. 保持终端运行。WorkBuddy 开新任务，选择支持工具的模型。实测使用内置 DeepSeek-V4.1-Flash。可复制下方请求，班号按本机实际情况替换。

> 请只使用 wenshu。先查未来两周课次和预选题源，用返回的 requestId 给 700、701 两班各出 2 题，每班 10 分，限时 15 分钟。返回重题数和教师预览链接，不送审、不发布。

在批改页选择「批量批改与统计 · 补练」，调整知识点与目标，点「复制给 WorkBuddy」。请助手调用 preview_practice 生成补练。教师在预览页送审后，可以带回任务编辑页，核对复测和班级再自行发布。此工具不读取学生作答。

教师打开链接后可核对来源、题面与答案。只允许 lesson_agenda、prepared_plans、preview_quizzes、draft_status、preview_practice 五个工具。助手看不到登录口令、授权码、成绩和学生答卷。课次、班号和预选摘要会进入外部助手上下文，只用已获准材料。实际选题、分值和去重由文枢工具完成。终端按 Ctrl+C 断开，再到网页撤销授权。若显示未连接，依次核对信任状态、会话终端和授权有效期。不能同时开两份教师会话。

## 通用 CLI 与 stdio

1. 在“备课中心 → 备课审阅 → 连接外部助手”选择只读或允许提交预览，按需设有效期。仅在当前进程设置 WENSHU_TOKEN，不要把授权码放入源文件、项目配置或命令历史。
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

需在教师网页勾选「允许提交预览」。打开返回的链接核对各班题目、答案与分值，确认整批送审后在备课审阅查看回执。不要转发带批次信息的链接。命令行和 MCP 使用同一套预览及教师确认流程，MCP 的 stdio 验证不代表特定宿主已完成接入。

本服务 canDraft=false，旧版 submit --send、batch --send 直写入口不可用。使用 [网页确认协议](../docs/课程大脑联调.md)。临时授权用完在页面撤销。离线自测运行 `python3 -B -m unittest discover -s tests`。
