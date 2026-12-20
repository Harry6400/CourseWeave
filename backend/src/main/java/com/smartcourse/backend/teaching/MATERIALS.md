# 教学资料的版本、可见范围和原件

教师可先上传草稿，核对来源页、代码行或字幕时间，再开放给指定教学班。正式发布任务前仍要核验资料版本与目标班级。班级成员、资料版本或可见范围变化时应重新读取，不能把旧链接当作授权。

## 接入约定

提供方为 teaching，调用方为教师资源页、备课附件选择器和后续学生端资料预览。新客户端使用 `/api/resources/v1/editions`，沿用开发版 Authorization。列表、元数据和预览句柄返回 ApiResponse，原件读取返回二进制流和实际 HTTP 状态。

| 请求 | 行为 |
|---|---|
| POST /api/resources/v1/editions | multipart 字段 courseId、resourceTitle、resourceType、file。可选 draft、audience、downloadEnabled、catalogNodeId、knowledgeNodeIds、analyze、transcribe。换版带 previousId 和 previousVersion |
| GET /api/resources/v1/editions/{id}?courseId=7 | 读取 revision、version、previousId、audience、hits、confirmed、purpose 与 changes |
| POST /api/resources/v1/editions/{id}/confirm?courseId=7 | 复核该版本的候选位置和用途。例如 `{"version":2,"positions":[0],"purpose":"课堂示范"}` |
| PUT /api/resources/v1/editions/{id}?courseId=7 | 编辑该版元数据和可见范围，使用读取到的版本，冲突时重读 |
| GET /api/resources/v1/editions/{id}/content | 鉴权后原件预览，支持单段 Range。显式传 download=true 时检查下载开关，返回附件 |
| POST /api/resources/v1/editions/{id}/content/preview | 同源播放器或 PDF 查看器申请临时预览，取 data.id 为 slot |
| GET 或 DELETE /api/resources/v1/editions/{id}/content/preview/{slot} | 浏览器附带原会话。GET 按版本和当前权限读取，DELETE 释放句柄。使用结束应释放 |

例如，教师为课程 7 的两个班备课。第一次上传带 `draft=true`，资料仅留在草稿。核对后传 `draft=false` 和 `audience=92` 只开放给 92 班。多班可重复传 audience。明确开放时省略 audience 表示全课程，空列表不合法。旧客户端换版同时省略 draft 和 audience 时保留原范围，未明确发布的草稿继续保留。个人代号、私有追问和复测记录不应写入公开附件。

## 文件与会话边界

- 新版本原件由 EditionFiles 管理，默认写入上传目录同级的 `data/teaching-originals/<上传目录名>`，可通过 `teaching.material-private-dir` 配置。备份时同时保存数据库和文件目录，禁止将该目录映射为公共静态路径。既有数据库需按实体变更核对 original_key 等字段。
- 预览句柄绑定当前会话、访问者、资料编号与版本。单会话最多 12 个，闲置 15 分钟过期。学生每次读取应满足账号启用、有效在班、开放班级和版本可见条件。只有任课教师能回看已替换的旧版。失效后关闭旧预览并重新打开。非同源页面按授权读取 Blob，大文件优先使用同源代理。
- TXT、CSV、脚本、Notebook 等按文本预览，PDF、图片和视频使用限选类型。关闭下载按钮不能阻止已获准查看者留存内容。Notebook 提取会忽略输出，但授权读取原文件仍可能看见输出和元数据，上传前先检查并清理。
- 已经放入公共 `/uploads/` 的历史文件没有自动迁移。开发版 `Bearer user-编号` 由公共集成提供，不能用于生产身份验证。上线之前需由公共组升级认证、迁移旧文件、核验静态映射和跨组调用方。本组只用合成资料验收。

实现参考 [Spring MVC 的 Range 请求说明](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-range.html)和 [OWASP 上传文件建议](https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html)。覆盖用例见 EditionContentHttpTest、TeachingStudioHttpTest 和前端资源预览测试。
