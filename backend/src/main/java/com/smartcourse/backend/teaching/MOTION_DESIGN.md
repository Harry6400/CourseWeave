# Python 教师端动效调研与验收

## 看一次教师的实际操作

在已登录的本机联调站打开 [工作台](http://127.0.0.1:5186/teacher/workbench)，选择 Python 数据分析一班，定位「多键连接」。以下数字来自本机的合成实训记录，切换数据集后以当前页面为准。

1. 在知识路径点「数据框」。这个点从左侧移到中心，知识路径重排，左侧建议跟着更新。点击「回到优先建议」或用下拉框回到「多键连接」。
2. 点「回放依据」。第一个环节显示本班课件的确认片段和位置，第二个环节显示当前图谱版本的关联教案。继续查看课堂观察和独立复测。每一步都可以点开核对，点暂停可停留阅读。
3. 一班示例中，确认引文 2 条、设计 1 份、观察 2 人次。独立复测通过 1 人次，仍需复练 1 人次，所以工作台建议用反例再练一次。下方分段条只比较这两类已核实人次。各环节按班级和知识点汇总，无法据此认定某条引文导致了某个学生的结果。
4. 打开 [知识图谱](http://127.0.0.1:5186/teacher/knowledge-graph)。点「数据框」，观察进入和离开的箭头。点「重播先修路径」可以再看一遍。选「多键连接」，确认「数据框」和「表连接」先汇入，随后流向「结果校验」。虚线保持静止。需要更远的影响范围时用「推演影响」。
5. 在「关系网」与「卡片」间切换，观察当前知识点移动到哪里。月亮按钮只切换画布底色。切到二班，再查看本班依据，空记录应明确指出缺口。二班不应出现一班的引文和教案。

## 参考案例与取舍

| 参考 | 可复用的方法 | 课程大脑中的决定 |
| --- | --- | --- |
| [Linear 界面重构](https://linear.app/now/behind-the-latest-design-refresh) | 减少工作区域之外的视觉竞争，保持熟悉的导航 | 保留左栏和首页配色。运动集中在路径、选中点及正在查看的环节 |
| [Material 3 Motion](https://m3.material.io/styles/motion) 与 [Fluent 2 Motion](https://fluent2.microsoft.design/motion/) | 区分常规操作与强调动作，用时间和顺序引导注意 | 普通按钮短反馈，切焦点轻微缓出，传递关系分层出现。连续操作可打断，不等待上一段完成 |
| [Motion for Vue](https://motion.dev/docs/vue-layout-animations) 与 [GSAP Flip](https://gsap.com/docs/v3/Plugins/Flip/) | 以稳定的元素身份连接不同布局，按初末位置的差值过渡 | 在 Vue 更新前后批量读取坐标，用 [Web Animations API](https://developer.mozilla.org/en-US/docs/Web/API/Web_Animations_API/Using_the_Web_Animations_API) 补偿画布缩放。工作台和图谱共用同一实现 |
| [React Flow 的 SVG 路径动画](https://reactflow.dev/ui/components/animated-svg-edge) 与 [MDN Motion Path](https://developer.mozilla.org/en-US/docs/Web/CSS/Guides/Motion_path) | 让标记沿实际边移动，方向和抵达位置有意义 | 复用贝塞尔曲线绘制、点击与路径动画。浏览器无法播放路径动画时仍保留方向箭头和节点名 |
| [G6 聚焦元素](https://g6.antv.antgroup.com/en/manual/behavior/focus-element) | 让用户在图中找回关注对象 | 保留定位和缩放操作。切换知识点时保持图中其他节点位置，避免每次重排丢失参照 |
| [Heer 与 Robertson 的图形过渡研究](https://idl.uw.edu/papers/animated-transitions) | 将同时发生的多种变化拆成可理解的阶段 | 先修汇入后再按最短跳数传播。复测回放先呈现来源，再给建议，老师可直接跳到任一步 |
| [AI Elements 步骤展示](https://elements.ai-sdk.dev/components/chain-of-thought) 与 [Shimmer](https://elements.ai-sdk.dev/components/shimmer) | 用可展开步骤展示任务进展，将加载提示限定于等待期 | 这里只回放已有教学记录。没有模型调用，也不生成推理文本。网络慢时显示核对中，未拿到结果前不推进 |
| [Rive 与 Strava 的交互案例](https://rive.app/blog/strava-year-in-sport-built-with-rive) | 将动画状态绑定到用户数据与操作 | 采用暂停、等待、播放、停止的显式状态。未来课堂投屏如需角色示范，可单独评估 Rive 资产和运行成本 |
| [Chrome 单页 View Transitions](https://developer.chrome.com/docs/web-platform/view-transitions/same-document) | 从列表项连续进入详情 | 可试用于选材进入设计的单个课件。涉及共享路由和页面快照，本轮保留现有导航，禁止跨班复用快照 |
| [ECharts 数据过渡](https://echarts.apache.org/handbook/en/how-to/animation/transition/) | 在数据更新时保持同一对象的连续性 | 可试用于同班同口径前后两次复测。当前展示最新记录，缺少两次可比结果时不画进步趋势 |
| [Chrome 滚动时间线](https://developer.chrome.com/docs/css-ui/scroll-driven-animations) | 使阅读进度跟随滚动位置 | 可用于长课件中引文位置和章节指示。工作台保留正常滚动，浏览位置不作为掌握证据 |
| [Three.js 按需渲染](https://threejs.org/manual/pages/rendering-on-demand.html) | 场景改变后再渲染 | 小图使用 SVG 和 HTML，保留文字、键盘和拖动能力。先记录大图瓶颈，再决定是否引入 GPU 绘制 |

## 实现边界

- 全课图谱在没有筛选、4 至 17 个点且不超过 64 条边时默认使用关系网。小图采用错位行列，为文字留出空间。按真实连线距离、先修逆向距离和穿过其他点的风险评分，最多交换六轮。初始顺序由 ID 决定。教师手动位置在关系网和卡片中分开保存。大图继续使用原有主题聚合与展开逻辑。
- 每一拍为 820 毫秒。直接先修先汇入，然后最多预览三层后续。多路径汇合时节点只在最早抵达层响应。先修环或可见数据里发现的缺失端点使自动预览停止。选中、悬停、位置和颜色都不能改变知识关系。
- 布局过渡为 410 毫秒。焦点与关系重新计算后立即可用。优先使用位移、透明度和缩放，线条绘制限于小图的相关路径，参见 [web.dev 动画性能](https://web.dev/articles/animations-guide)。这些时间是当前参数，尚未做教师可用性实验或低端设备帧率测量。
- 教学回放按用户点击启动，每步在已有内容可核对后停留 4.4 秒。暂停后继续会从当前步骤重新计时。缺记录、班级不可见、版本不符或部分返回都停止自动推进。切换班级或知识点清空旧详情，取消旧请求和定时器。打开详情只读，不触发写入。
- 系统偏好减少动态效果时默认静态。使用动效开关后，在本页会话内共享偏好。静态模式可逐步查看。后台不继续自动推进。参考 [W3C 交互动效](https://www.w3.org/WAI/WCAG22/Understanding/animation-from-interactions) 与 [暂停、停止、隐藏](https://www.w3.org/WAI/WCAG22/Understanding/pause-stop-hide)。

## 下一轮怎样判断动效有用

让教师分别用静态和动态版完成同一组等难度操作，轮换体验顺序。记录能否找全直接先修、是否误把相关当先修、能否定位复练建议的原文和复测人次，以及完成时间和主动关闭动效的次数。逐项判断收益。如果传递路径更好理解但动画拖慢选材，只保留路径动效。

回归入口位于 `frontend/tests/teaching` 的 `lessonStars.test.ts`、`graphWorkspace.test.ts` 和 `workbenchFlow.test.ts`。另在 390 像素窄屏及桌面检查底排遮挡、图标清晰度、切班时的旧资料和静态模式。
