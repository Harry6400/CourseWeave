# 评估专家前端

在本目录维护任务中心、题库组卷、成绩分析、互动答疑。新增页面和菜单改 routes.ts，测试放 tests，编辑器依赖在本目录安装。公共登录、请求封装和通用组件沿用宿主。课程、资源和图谱只从 frontend/src/teaching/public.ts 引用。stores/knowledgeHub.ts 是旧演示数据，不能用它生成的本地 ID 证明正式图谱已联通。不要向课程组目录写入代码。
