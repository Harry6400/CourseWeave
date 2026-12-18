# 评估专家后端

只在本目录 java、resources、test 下维护任务、题库、批改、成绩、答疑和 WebSocket。使用 assessment.lookup 查询课程、班级、学生、知识点和学习记录。禁止引入课程组写仓库，禁止修改共享实体后依赖 JPA 自动回写。成绩设置使用 assessment_grade_settings。工作流配置使用 assessment.dify 前缀。保留默认包不含评估模块的行为。
