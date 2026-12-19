# 教学端联调接口

适用于本分支的教学版和联合版。根目录原说明里的“空图整批确认”和“仅按标题匹配”描述了早期版本。新接口保留空图导入，同时支持选择追加和本地查找原文。模型默认关闭，演示使用合成数据。教师端接入前先从当前服务登录，使用返回的 Bearer 令牌。演示身份与静态文件均限本机使用。

## 课程与教学班

1. 教师调用 `GET /api/classes?page=1&pageSize=50`。读取 `data.records` 和 `data.total`，跨页时按班级 id 去重。假设一班、二班的 id 为 7、8，两个记录的 courseId 均为 7。
2. 用 `GET /api/classes/7` 读目录，`GET /api/knowledge/graph?courseId=7` 读图谱。教师按课读取，学生端请使用各自身份和已约定的学生端接口。当前规则按同一教师、同名课程下最早创建的非导入教学班确定 courseId。它不是独立课程表的主键。
3. 目录条目用 knowledgeNodeIds 关联图谱。旧 knowledgePoints 文本只供核对。主归属由节点的 catalogNodeId 表示，额外章节可引用同一点。解除节点主归属向节点更新接口传 catalogNodeId 为 0，删除章节前先核实引用。

## 任务关联预检

提供方为课程组，调用方为任务编辑和发布模块。以教师身份请求 `POST /api/knowledge/validate-task`，使用 JSON。

```json
{"courseId":7,"classId":8,"knowledgeNodeIds":[11,12,11]}
```

成功响应示例

```json
{"code":200,"message":"success","data":{"courseId":7,"classId":8,"knowledgeNodeIds":[11,12]}}
```

- 核对登录教师、课程、教学班和至少一个已确认的本课程知识点。空选择、跨课、未确认和已删除的节点均失败。不能只提交名称。调用方同时检查 HTTP 状态和响应 code，失败保留原草稿并显示 message。
- 此接口只校验，不写任务，也不会预留节点。最终发布仍须在发布写入时复核，固定当时的任务与知识点版本，并建立已发布引用的删除保护。任务中心和评估侧旧示例尚未接通。
- 不能把此接口当作学生作答记录或成绩来源。学生没有回应时保持未知。

## 资料核对

| 接口 | 输入与结果 |
|---|---|
| `GET /api/resources` | 教师可按 courseId、classId、catalogNodeId、resourceType、keyword、page 和 pageSize 筛选。学生用本人身份和班级，不传教师的 courseId。每页 1 至 1000，按资源 ID 倒序 |
| `POST /api/resources/mentions` | multipart 的 courseId、file。本机查已确认节点名，返回 nodeId、name、location、quote、fragmentCount。最后一项是命中片段数。文件不入库，不调用外部模型 |
| `POST /api/resources` | multipart 的 classId、uploaderId、resourceTitle、resourceType。文件用 file，LINK 用 linkUrl。可重复传 knowledgeNodeIds，可传 catalogNodeId、durationSeconds、downloadEnabled。兼容旧 uploaderId 参数，归属取登录身份 |
| `PUT /api/resources/{id}` | 元信息更新。省略目录字段保留原值，传 0 解除目录归属。省略 knowledgeNodeIds 保留原值，空数组解除所有知识点。文件换版请另存为新资源 |
| `POST /api/resources/{id}/reuse` | 传 JSON，如 `{"targetClassId":8,"knowledgeNodeId":11,"updatedAt":"2026-12-01T08:30:00"}`。时间取来源记录的原值。只允许本人同课不同班、可读本地文件，目标班须开放。沿用目录与所有已确认关联，返回新的资源 ID。重复或来源变化时重读，不重复提交 |
| `GET /api/resources/{id}/tracking` | 教师取视频资料记录，coverageAvailable 为真时可展示 averageCompletionRate。分母是有有效播放区间的人数和已知时长。单人区间去重，不按班级人数计算，不代表掌握率 |

查找原文支持文字 PDF、PPTX、DOCX、UTF-8 TXT 或 MD。上限 20 MB、PDF 150 页、提取内容含标记 24000 字符。图片、扫描件及视频可人工关联。材料中出现一个术语，只能说明该处值得核对。旧 `/api/ai/knowledge-extract` 未启用。downloadEnabled 仅控制下载入口，公共静态路径尚未实现文件逐次鉴权。

## 图谱增量与编辑

- `POST /api/ai/knowledge-graph-draft` 传 multipart 的 courseId、file。已有图追加时显式传 append=true。外发前核实材料授权。读取预览 id、draft 和 conflicts。预览不会写入正式图谱。
- `POST /api/ai/knowledge-graph-draft/{id}/confirm?courseId=7` 传 `{"nodeCodes":["K1","K2"]}`。不传请求体时按原约定整批确认。选择为空、冲突或预览失效均不写入。仅保留两端都被勾选的关系。未选父级时，子点作为独立节点导入。预览保存在服务进程内，重启后重新生成。
- `POST /api/knowledge/edges` 新建关系，`PUT /api/knowledge/edges/{edgeId}` 更新，示例 `{"sourceNodeId":11,"targetNodeId":12,"relationType":"PREREQUISITE"}`。前置边从先学的点指向后学的点，CONTAINS 从父指向子，RELATED 对称。手工编辑和导入均检查重复、层级冲突和循环。
- 验收时至少检查两班同课、同名跨课、无效班级、软删除、重复复用、预览过期以及重启后仍能按正式 ID 查回结果。测试入口为 ResourceWorkflowTest、KnowledgeGraphTest、RosterIntegrityTest、TeachingMediaAccessTest。
