# 从教师备课到任务交接

教师从「备课审阅」新建五类任务，或以单课授权接收命令行整理的建课材料、题目和备忘。命令行与 MCP 复用同一教学服务。审阅和历史版本都保存在本机教学数据库。教学服务不创建考试、作业主记录或学生分数。

## 接口和身份

前缀为 `/api/knowledge/v1/assistant`。读 HTTP 状态后还要核对 JSON 的 `code`，成功值为 200。教师路径带 `?courseId=1`，按当前用户与课程的归属检查。演示工程的现有登录仅限可信本机测试。真实部署要先由共享身份服务验证登录，再配置传输加密、生产存储和访问审计。

| 调用者 | 方法及相对路径 | 约束和结果 |
|---|---|---|
| 教师 | POST、GET `/grants`，DELETE `/grants/{id}` | 名称、1/24/168 小时、是否写草稿。缺省只读。只在创建时返回一次课程授权码，服务保留摘要，可撤销 |
| 助手 | GET `/agent/context` | Bearer 单课授权，省略 courseId。返回班级、图谱、课次、资料版号、已明确共享的有效教学偏好 |
| 助手 | POST `/agent/drafts`，GET `/agent/drafts/{id}` | `requestId` 和 `proposal`。同一授权下同号同内容返回原回执，同号异内容拒绝。只能查本连接的编号、版次和状态 |
| 教师 | GET、POST `/drafts` | GET 默认最近 50 条，用 `before` 继续。POST 创建本课待审稿 |
| 教师 | GET、PUT `/drafts/{id}` | PUT 提交版次、动作、内容与变更理由。遇到 409 先保存本地文字，再核对新版 |
| 教师 | GET `/drafts/{id}/approved/{revision}` | 查当时已确认的设计、知识点及出处。备忘不复制到该历史 |
| 教师 | GET `/drafts/{id}/handoff` | 实际查询串使用 `?courseId=…&revision=…&brief=false`。只准当前已核准版。true 为简化学习要求 |
| 教师 | POST、GET `/drafts/{id}/observations` | 匿名汇总按外部任务及版本绑定，按轮次和知识点回读，保留对应的历史版本 |

`SAVE` 保留待审稿，`APPROVE` 核对后采用，`REOPEN` 重新打开，`ARCHIVE` 归档，`FORGET` 清除备忘内容。有反馈的设计不可重新编辑，另做变式。图谱变更后，不用当前名称解释旧回执。确认备课材料与将预览导入图谱是两次独立操作。

## 给学生与评估子系统

1. 发题前读取当前课的图谱与版本。用 `POST /api/knowledge/v1/references/validate` 提交 `courseId, classId, graphVersion, knowledgeNodeIds`。本课程的 HOMEWORK、READING、VIDEO、EXAM、CHECKIN 都须关联至少一个有效点。空选、跨课、版本过期停止交接。发布方还应在自己的写入路径复核。
2. 教师在网页确认设计，生成版本化引用。教师包 `wenshu.teacher-candidate.v1` 只含已选题，可能含答案、解析和独立检验办法，限教师及授权的评估服务。`wenshu.learning-brief.v1` 只交学习目标、任务标题和 AI 使用规则等信息，须人工检查自由文本。两个包都返回 `published=false`，不代表发布成功。
3. 任务中心保存原任务号、版次及教学引用。学习端依据任务中心的实际发布范围展示。教学端现有记录接口只接受教师身份，不要把教师令牌转交给学生端。服务间身份与真实回传需各组另行联调。
4. 核对 `courseId, classId, graphVersion, referenceId, draftRevision, externalTaskId, taskVersion, roundId, knowledgeNodeId`。条件用 `OBSERVED`、`GUIDED`、`INDEPENDENT` 区分。`enrolled ≥ responded ≥ assessed ≥ correct + missedUnmatched + missedRepeat`。只按首要表现计一次，未答和未判定分开，缺少记录不记零分。首次回执决定外部任务及版本。重复投递不增加记录，同轮内容有变动会拒绝。
5. 双方联合验收时，用一份新任务编号回查发布、学生作答、批改、教学端同一次独立复测。测试错班和错版，再重启三端复查。现有合成数据不能替代此项。

## 选用在线模型

默认关闭。教师可用本地匹配和手动编辑。授课者允许使用指定材料后再开启在线服务。可在后端进程临时配置 `AI_PROVIDER=responses`、`AI_BASE_URL=https://api.openai.com/v1`、`AI_MODEL=gpt-6-luna`、`AI_API_KEY`、`AI_MAX_REQUESTS=12`。密钥不进前端、仓库或文档。该模式只接受上述模型和官方地址。一次启动按发出请求计数，包含失败和分批，不自动重试。它不限制其他供应商，也不等同于金额上限。请求指定 `store=false`，输入正文仍会发送到外部服务。

先在预检页确认段落、预计批次与费用，再运行。候选节点只给出一个父节点编号，后端据此计算层级和包含边并核验引文。新的先修建议初始不勾选。优先看短引文、疑似预告和近似名称，另抽查普通项再导入。别名、同名异义、合并范围和先修必要性由教师核定。试验记录只适用于已标明的人工合成样本。

实现参照 [Responses API](https://developers.openai.com/api/reference/resources/responses/methods/create)、[结构化输出](https://developers.openai.com/api/docs/guides/structured-outputs) 和 [GPT-6 Luna 模型页](https://developers.openai.com/api/docs/models/gpt-6-luna)。
