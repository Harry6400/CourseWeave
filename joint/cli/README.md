# 文枢 CLI · 单课程联合版

Python 3.10 或以上。从本目录运行。已有旧工具、离线练习和连接器可继续用于原环境。联合版默认连接回环地址 18138，教师网页 15438。用 WENSHU_BASE_URL 和 WENSHU_WEB_PORT 切换到别的本机端口。切库后需要重新授权并重新生成预览。

## 教师配套 Skill

[文枢教师助手](skills/wenshu-teacher/SKILL.md) 随 CLI ZIP 提供。支持自定义技能的宿主可导入整个 `skills/wenshu-teacher` 文件夹，或直接指定其中的 SKILL.md。先按下节连接文枢。技能提供操作步骤，实际权限由文枢校验。安装 CLI 不会自动启用技能。

**WorkBuddy 实测方式（macOS，5.13.4）**

1. 启动文枢并在解压后的 `wenshu` 目录运行 `python3 -B wenshu.py login` 和 `python3 -B wenshu.py status`。使用 Python 3.10 或以上。只读权限可以查课，生成预览至少需要「辅助备课」。
2. 把整个 `skills/wenshu-teacher` 目录复制到 `~/.workbuddy-ai/skills/`，确认文件路径为 `~/.workbuddy-ai/skills/wenshu-teacher/SKILL.md`。已有同名技能时先核对版本。CLI 保留在原安装位置。
3. 在 WorkBuddy 新建任务，填写下面的请求，将占位文字换成本机目录。测试自动选择时，无需输入斜杠指令或技能名。

> 帮我在文枢里给演示 01 班和 02 班备课。用随包的 practice.csv 各出两道练习，每班 10 分、15 分钟，尽量不重题，把两班结果和教师预览入口并列给我。只生成预览，不送审、不保存正式试卷、别发布。只用已登录的文枢目录「本机 CLI 目录」，不要读取凭据文件。

展开任务的执行记录，检查是否出现 `wenshu-teacher` 和双班组卷命令。成功时应收到同批两份预览，`sent=false` 且 `published=false`。教师在网页逐班核对题目和解析。源码目录中的示例文件是 `示例/课前两问.csv`，打包后名为 `practice.csv`。

本次实测走便携版 CLI。若使用已连接的 MCP，助手可改用 `prepared_plans` 和 `preview_quizzes`。需要按学情命题时，参见[自主备课](#自主备课)。

## Agent 桌面接入

可选的 Agent 包括 WorkBuddy、豆包工作、Kimi Code、DSH 等。课程实测与演示仅使用 WorkBuddy，其他客户端需核对本地 MCP（stdio）支持情况。

1. 打开教师头像菜单 → 外部 Agent。悬停「复制安装说明」可预览并选取文字，点击复制全文交给助手。也可点「复制安装命令」，保持文枢运行，在同一台电脑的终端执行。安装到用户目录后，将输出的 wenshu 配置添加到 Agent 的本地 MCP 连接器。升级后请更新连接器路径。手动安装可下载 ZIP 并完整解压至固定目录，运行 `python3 -B agent.py config` 获取配置。
2. 在教师端新建密钥。查日程选基础只读，提交预览选辅助备课。基于班级学情自主命题选智能教学，按人分析选深度分析。完整密钥只出现一次。运行安装器输出的 login 命令（手动解压时在 CLI 目录运行 `python3 -B wenshu.py login`），亲自在终端提示处输入。Windows 包内可直接双击 AGENT.cmd。不要把密钥发给助手或写进命令行。
3. 运行安装器输出的 status 命令（手动解压时用 `python3 -B wenshu.py status`）核对连接。关闭配置终端后，Agent 会按需调用同一用户的 CLI。需要保留文枢教学服务。Windows 按当前用户用 DPAPI 加密，macOS 和 Linux 保存在本人家目录 .wenshu 下，目录权限 0700，文件权限 0600。按本机服务端口分开保存。环境变量 WENSHU_API_KEY 和兼容的 WENSHU_TOKEN 优先。
4. 在 Agent 中启用工具，按实际班号尝试下方请求。默认提供脱敏练习样例，基础只读可查课表、图谱和资源目录。只有教师能送审或发布。

> 请只使用 wenshu。先查未来两周课次和预选题源，用返回的 requestId 给 700、701 两班各出 2 题，每班 10 分，限时 15 分钟。返回重题数和教师预览链接，不送审、不发布。

在批改页选择「批量批改与统计 · 补练」，调整知识点与目标，点「复制给 Agent」。请助手调用 preview_practice 生成补练。教师在预览页送审后，可以带回任务编辑页，核对复测和班级再自行发布。此工具不读取学生作答。

教师打开链接后可核对来源、题面与答案。保留 lesson_agenda、prepared_plans、preview_quizzes、draft_status、preview_practice，新增 course_map、learning_evidence、preview_paper。助手无需持有登录口令和 API 密钥。课次、班号和预选摘要会进入外部助手上下文，只用已获准材料。实际选题、分值和去重由文枢工具完成。运行 `python3 -B wenshu.py logout` 移除本机凭据。教师可在头像菜单里停用、恢复或撤销密钥。可选 1 小时、24 小时、7 天或长期。长期密钥的预览自最后提交起有效七天。旧的短期凭据仍按原到期时间处理。

## 让 CLI 操作教师工作区

用现有的文枢密钥完成 CLI 登录后，在本机交互终端运行 `authorize`。新旧密钥默认都没有扩展权限。扩展授权覆盖整门课，需密钥覆盖全部开放班并由教师明确同意；涉及个人记录还需要「深度分析」。只需要看某个班时，保留原来的分班授权，使用下文的 `evidence` 和预览工具。

| 返回模式 | 实际效果 |
| --- | --- |
| `read` | 读取所选内容，导出表格需单独授权 |
| `write` | 直接执行，教师也可将该项改为每次确认 |
| `confirm` | 只提交请求，教师使用 `pending` 和 `decide` 查看具体内容后执行或拒绝。发布、改分、删除等操作只能走此流程 |

### 教师授权与审批

以下三条命令仅供教师本人在交互终端使用，桌面 MCP 无法调用。核对地址、端口和密钥编号后，依次输入教师账号和密码，两项均不回显。凭证不写入文件或参数，命令结束时注销临时教师会话。每次仅管理当前密钥。

```sh
python3 -B wenshu.py authorize
python3 -B wenshu.py authorize --read 'task.*' --allow 'lesson.*' --confirm question.create --deny lesson.cancel
python3 -B wenshu.py pending
python3 -B wenshu.py decide 123
```

- `authorize` 不带参数时列出全量目录、当前授权和每项允许的模式。添加选项时仅调整匹配项，可用逗号、重复选项、模块通配符或单独的 `'*'`。终端会显示权限变化，确认后输入「授权 7」保存，7 换成提示的密钥编号。未按提示输入则取消。
- `--read` 只开通匹配的读操作，含导出，不关闭原有写权限。`--allow` 按各操作允许的最低限制开通。`--confirm` 把匹配的写操作设为逐次确认。`--deny` 关闭匹配项。冲突按上述顺序处理，后者优先。批量录题沿用 `question.create` 权限。
- 如确需开放当前等级允许的全部操作，可运行 `python3 -B wenshu.py authorize --allow '*'`。先核对涉及个人资料、成绩、题目答案、邀请码及导出的条目。等级不足的项会跳过，发布、改分、删除仍需教师逐次确认。`python3 -B wenshu.py authorize --deny '*'` 清空扩展权限，保留基础等级。保存变更会使这把密钥的待确认请求失效。
- `pending` 列出这把密钥的待确认请求。用实际的数字记录编号替换 `decide 123` 中的 123，核对操作目标、参数与附件。若有附件，可用 `shasum -a 256 文件名` 和 `fileHash` 比对原件。输入「执行 123」或「拒绝 123」处理这一项，其他输入保持待确认。创建或导入学生账号时，请教师妥善保管终端返回的初始密码。
- 请勿将教师密码、临时票据或确认输入交给 Agent。审批命令没有批量同意、免密或自动确认选项，不接受重定向与管道。

### 查询已授权的操作

先用下面的命令查看密钥当前能做什么。没有任何扩展授权时，`operations` 返回空列表。普通 `status` 中的 `canPreview` 只表示传统的备课预览权限。

```sh
python3 -B wenshu.py operations
python3 -B wenshu.py operations task.
python3 -B wenshu.py do task.list --json '{"classId":700,"page":1,"pageSize":10}'
```

`inputs` 列出参数名称与类型，可选字段按需填写。路径编号和查询条件放在外层，正文放进 `body`。长参数或含学生信息的内容用 `--input 本机参数.json` 代替 `--json`，避免进入终端历史。下面以 macOS 终端及合成班级为例，按实际查询结果替换编号、日期和版本。写入会影响所连接的课程。

### 备课、图谱与任务

```sh
python3 -B wenshu.py do lesson.list --json '{"classId":700}'
python3 -B wenshu.py do lesson.create --request-id lesson-700-01 --json '{"body":{"classId":700,"title":"函数的返回值","start":"2027-01-05T10:00:00","end":"2027-01-05T10:45:00"}}'
python3 -B wenshu.py do graph.get
python3 -B wenshu.py do graph.add --request-id graph-001 --json '{"body":{"nodeName":"退款函数的边界条件","difficulty":"基础","status":"DRAFT"}}'
python3 -B wenshu.py do task.create --request-id draft-700-01 --json '{"body":{"classId":700,"taskType":"HOMEWORK","taskTitle":"解释退款金额的边界条件","submitMethod":"TEXT","totalScore":10,"scoreComponent":"作业"}}'
python3 -B wenshu.py receipt draft-700-01
```

调整已有课次用 `lesson.edit`，外层传查询得到的 `key`，在 `body` 里带上原 `revision` 和修改后的完整课次。用 `lesson.cancel` 时在外层传 `key`、`revision`。`task.create` 固定存草稿。新建并发布用 `task.publish`，修改现有草稿用 `task.edit`，修改已发布任务或将草稿发布用 `task.update`。发布必须由教师确认。发布前检查正式知识点、时间、班级和学生可见范围。

### 题目、组卷与资源

```sh
python3 -B wenshu.py do question.template-file --download 题库模板.xlsx
python3 -B wenshu.py do question.import --file 题目.xlsx --json '{"confirm":false}' --request-id check-001
python3 -B wenshu.py do question.import --file 题目.xlsx --json '{"confirm":true}' --request-id import-001
python3 -B wenshu.py do question.list --json '{"classId":700,"page":1,"pageSize":10}'
python3 -B wenshu.py do question.export --json '{"body":{"questionIds":[101,102]}}' --download 两道题.xlsx
python3 -B wenshu.py do paper.create --request-id paper-001 --json '{"body":{"classId":700,"paperTitle":"函数随堂练习","durationMinutes":10,"questions":[{"id":101,"score":5},{"id":102,"score":5}]}}'
python3 -B wenshu.py do resource.upload --file 讲义.pdf --request-id source-001 --json '{"classId":700,"resourceTitle":"第 5 章讲义","resourceType":"PDF","knowledgeNodeIds":[47]}'
```

填写下载的模板后另存为题目.xlsx。先校验再导入，查看返回的有效行、错误明细和实际导入数。`confirm:true` 表示请求导入通过校验的行，仍服从密钥的授权方式。题目表上限 5 MiB，CLI 的其他上传上限 8 MiB。导出必须用 `--download` 指定新文件，不能覆盖原件。试卷草稿用已有题目编号组装，`paper.publish` 另行确认。

也可把下面的结构化内容保存为 题目.json，再运行 `python3 -B wenshu.py do question.bulk --input 题目.json --request-id quiz-001`。每个元素使用 `question.create` 的正文结构。将示例知识点编号替换为本课编号。

```json
{"questions":[
  {"classId":700,"questionType":"SINGLE","stem":"len([5, 5]) 的返回值是多少？","options":["1","2","5","10"],"answer":"B","analysis":"重复元素也计入长度。","difficulty":"EASY","score":4,"knowledgeNodeIds":[47]},
  {"classId":700,"questionType":"SHORT","stem":"如何求列表中不同整数的个数？","answer":"先用 set 去重，再用 len 计数。","analysis":"去重和计数各 2 分。","difficulty":"EASY","score":4,"knowledgeNodeIds":[47]}
]}
```

`question.bulk` 每批 1 至 100 题，沿用 `question.create` 的权限。每题独立执行，分别查 `receipt quiz-001-001`、`receipt quiz-001-002`。失败会停止，已完成的题保留。网络中断后用同一批次号、原题序和原参数续传。要修改题目时先查回执，只为尚未写入的题目另建批次。

### 批改与回执

```sh
python3 -B wenshu.py do grading.item --json '{"tid":71022,"id":901}'
python3 -B wenshu.py do grading.draft --request-id review-001 --input 批改草稿.json
python3 -B wenshu.py do grade.preview --json '{"taskIds":[71022]}'
```

作业批改草稿可写成 `{"tid":71022,"id":901,"body":{"revision":"换成刚查到的版本","score":8,"comment":"请补充空列表测试。","share":false}}`。正式批改前重新查阅最新版本，再用 `grading.review` 传入外层 `action` 为 `CONFIRMED` 的请求。发布成绩和更正已发布成绩分别使用 `grade.publish` 和 `grade.correct`，均需教师终端确认。

写操作使用独立的 `--request-id`，长度 8 至 80 位，批量录题最多 76 位，允许英文字母、数字、横线、下划线。超时后用原密钥和原编号查询 `receipt`。重试同一操作须保留原编号和参数，修改内容时换新编号。回执中的 `id` 是操作记录编号，业务对象编号以首次执行返回的 `result` 或业务列表为准。

| 回执 | 含义 |
| --- | --- |
| `DONE` | 直接操作已执行，具体结果看业务返回值 |
| `PENDING` | 仅已排队，等待教师决定 |
| `APPROVED` | 教师已确认并执行 |
| `REJECTED` / `EXPIRED` | 已拒绝或已失效，未执行 |

### 桌面 Agent

`agent.py` 的 `teacher_operations` 按 `prefix` 查询可用操作，`teacher_action` 接收 `action`、`args` 及写入用的 `requestId`，`teacher_receipt` 按 `requestId` 查回执。传给 `args` 的内容与终端 `--json` 相同。上传和下载文件由教师在终端明确选择，MCP 不接受本机路径。旧的 `wenshu.py mcp` 继续提供原预览工具。

> 先查 teacher_operations 中的 task. 权限。为演示 01 班创建一份满分 10 分的作业草稿，要求用例子解释默认参数。只创建草稿，不发布。给我请求编号、回执状态和草稿编号；若仍待确认就说明尚未写入。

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

第二行是 stdio 服务，供 MCP 宿主调用。用生成器可把题源指纹固定在连接器中。调用顺序为 course_context、prepared_plans、preview_quizzes。示例参数为两个开放班的 classIds、count=2、total=10、minutes=15、title 和预选题源 requestId。这一组预览工具不读取学生名单、答案和成绩。外部助手返回教师链接，由教师在网页核对题面、来源及答案，确认送审后才有回执。另选“存为试卷草稿”才写题库和试卷，发布始终在原任务流程操作。draft_status 仅回读本授权的回执。

## 终端直接发起预览

以下两种方式任选其一。stage 接受 1 到 10 份已有的本地方案 JSON。quiz 使用本次预选的 CSV 题源为同一门课的两个教学班生成预览。请按 context 返回的班号和实际知识点替换示例值。

```sh
python3 -B wenshu.py stage one.json two.json
python3 -B wenshu.py quiz --question-file 示例/联合版练习.csv --class-id 700 --class-id 701 --count 2 --total 10 --minutes 15 --title '订单核对 · 双班课堂练习'
```

需在教师网页选择辅助备课或以上权限。打开返回的链接核对各班题目、答案与分值，确认整批送审后在备课审阅查看回执。不要转发带批次信息的链接。命令行和 MCP 使用同一套预览及教师确认流程，MCP 的 stdio 验证不代表特定宿主已完成接入。

本服务 canDraft=false，旧版 submit --send、batch --send 直写入口不可用。使用 [网页确认协议](../docs/课程大脑联调.md)。停用或撤销请在「外部 Agent」页操作。离线自测运行 `python3 -B -m unittest discover -s tests`。
