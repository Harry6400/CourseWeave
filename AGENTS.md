# 课脉教师端开发边界

先读 [两组分工与联调](docs/教师端分工.md)，按本次任务选组。打开联合模式只用于联调，不改变文件归属。

| 本次任务 | 日常可写范围 | 工作区检查 |
|---|---|---|
| 课程大脑 teaching | `frontend/src/teaching/`、`frontend/tests/teaching/`、`backend/src/{main,test}/java/com/smartcourse/backend/teaching/` | `node scripts/check-scope.mjs teaching` |
| 评估专家 assessment | `frontend/assessment/`、`backend/src/assessment/` | `node scripts/check-scope.mjs assessment` |
| 公共集成 | 其余路径以及 `frontend/src/teaching/public.ts` | 单独提交，验证两种模式 |

- 先看 `git status -sb`，保留已有改动。各组在独立分支和独立工作目录开发。按所属目录的 AGENTS.md 执行，禁止顺手全库格式化或统一替换另一组文件。
- 日常业务只改本组源码和本组测试。对方模块、共享入口和依赖配置可读。需要调整公共接口时，写清调用方、提供方、兼容方式和样例。明确指定的集成任务可改公共区，单独核验两版。
- 任务中心的旧页面、提交、试卷和批改在 assessment。课程知识点、资料来源与关联校验由 teaching 提供。主记录和发布服务最终归属尚待确认，不在两处各造一份任务。不可通过复制另一组内部模块解决编译问题。
- 提交前从根目录运行对应工作区检查和 `node scripts/check-scope.mjs imports`。出现非本组改动先查来源，禁止用 reset、清空目录、还原他人文件等方式消除提示。只暂存本次文件。
- 不提交真实师生资料、原始压缩包、密钥、数据库、录屏与构建产物。保留评估模块默认关闭的设置。使用本地合成数据验证。
