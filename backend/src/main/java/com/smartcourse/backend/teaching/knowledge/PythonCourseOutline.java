package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.teaching.knowledge.PythonMap.Definition;
import com.smartcourse.backend.teaching.knowledge.PythonMap.Link;
import com.smartcourse.backend.teaching.knowledge.PythonMap.Topic;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Curated teaching tasks for Python编程与数据分析基础. Codes are stable across lesson and
 * course scopes. Unit membership is separate from the learning prerequisites.
 *
 * Curriculum references (not quotations or evidence from the teacher's files):
 * https://docs.python.org/zh-cn/3/tutorial/
 * https://numpy.org/doc/stable/user/absolute_beginners.html
 * https://pandas.pydata.org/docs/getting_started/intro_tutorials/
 * https://pandas.pydata.org/docs/reference/api/pandas.merge.html
 * https://docs.python.org/zh-cn/3/library/statistics.html
 * https://matplotlib.org/stable/users/explain/quick_start.html
 */
final class PythonCourseOutline {
    private static final int LEAVES = 96;
    private final Topic[] topics = new Topic[LEAVES + 12];
    private final List<Link> links = new ArrayList<>();

    private PythonCourseOutline() {}

    static Definition build(List<Topic> lesson) {
        var plan = new PythonCourseOutline();
        for (int i = 0; i < lesson.size(); i++) plan.topics[i] = lesson.get(i);
        plan.language();
        plan.programs();
        plan.data();
        plan.interpretation();
        plan.connections();
        return new Definition(List.copyOf(Arrays.asList(plan.topics)), List.copyOf(plan.links));
    }

    private void unit(int number, String title, String difficulty, String goal, int... children) {
        int id = LEAVES + number;
        topics[id - 1] = new Topic(String.format(Locale.ROOT, "PU%02d", number), title, difficulty, goal);
        for (int child : children) links.add(new Link(id, child, "CONTAINS"));
    }

    private void point(int id, String title, String difficulty, String task, int... prerequisites) {
        if (topics[id - 1] != null) throw new IllegalStateException("重复知识点编号 PY" + id);
        topics[id - 1] = new Topic(String.format(Locale.ROOT, "PY%02d", id), title, difficulty, task);
        needs(id, prerequisites);
    }

    private void needs(int target, int... prerequisites) {
        for (int source : prerequisites) links.add(new Link(source, target, "PREREQUISITE"));
    }

    private void language() {
        unit(1, "Python 与运行环境", "入门",
                "从空白环境运行第一个程序，解释输入如何变成值、表达式如何产生结果，并检查重新运行时能否复现。", 13, 14, 15, 1, 16, 17, 18, 19);
        point(13, "解释器与脚本", "入门",
                "用同一个解释器交互计算 2 + 3，再运行保存为 .py 的脚本。给表达式加上 print，比较两次终端输出。");
        point(14, "交互式笔记本", "入门",
                "区分 Jupyter Notebook 的代码与 Markdown 单元。打乱执行顺序后重启内核并从头运行，找出依赖旧变量的单元。", 13);
        point(15, "代码缩进与注释", "入门",
                "从冒号和缩进识别语句块。移动一行输出语句，判断它属于块内还是块外，并用 # 注明修改意图。", 13);
        needs(1, 13);
        point(16, "输入与输出", "入门",
                "用 input 读取线路编号和乘客人数，检查两者的初始类型。使用 print 和 f 字符串输出带单位的乘车记录。", 1);
        point(17, "数值运算与优先级", "入门",
                "用 125 秒计算整分钟与剩余秒数，比较 /、//、% 的结果。给平均速度公式加括号，检查分母是否包含全部行程。", 1);
        point(18, "数值与文本转换", "入门",
                "对 '007'、'7.5' 和空串分别尝试 int、float、str。记录无法转换的输入，判断哪些字段应保留文本形式。", 16);
        point(19, "比较与布尔运算", "入门",
                "构造低于、等于和高于阈值的输入，逐步判断比较式与 and、or、not 的结果。用短路条件保护零分母。", 1);

        unit(2, "文本与容器", "入门",
                "把一条记录拆成字段，再组织多条记录。比较顺序、唯一性、键查找与可变性对数据保存方式的影响。", 20, 21, 2, 22, 23, 24, 25, 26);
        point(20, "字符串处理", "入门",
                "清理 ' A01 | 北站 ' 的两侧空白，用 strip、split 和 join 拆分再拼接。核对连续分隔符产生的空字段。", 1);
        point(21, "索引与切片", "入门",
                "在车站名称序列里取首站、末站和中间三站。用负索引、步长与切片右端不包含的规则预测结果。", 1);
        needs(2, 1);
        point(22, "列表增删与排序", "基础",
                "对到站时间列表分别使用 append、extend 和 pop，比较 sort 原地修改与 sorted 返回新列表的区别。", 2, 21);
        point(23, "元组与解包", "基础",
                "把一对起止站存为 tuple，用解包分别取出站名。比较元素个数不匹配时的错误与使用星号收集余项的结果。", 21);
        point(24, "字典取值与更新", "基础",
                "用告警编号查找严重程度。比较下标访问缺键时的 KeyError 和 get 的默认值，区分缺键与字段值为 None。", 2);
        point(25, "集合运算", "基础",
                "将行程和告警中的线路编号转成 set，分别求交集、并集和差集。说明为什么集合不能还原重复次数与原顺序。", 2);
        point(26, "引用与浅拷贝", "基础",
                "给嵌套列表创建别名和浅拷贝，分别替换外层元素与修改内部列表。通过两个变量的内容解释哪些对象仍被共享。", 2);

        unit(3, "条件与迭代", "基础",
                "把筛选、计数与提前终止写成可追踪的步骤，用空输入、重复记录和临界值验证程序分支。", 27, 28, 29, 30, 31, 32, 33, 34);
        point(27, "条件分支", "入门",
                "用 if、elif、else 将延误分钟数分级，先预测 0、5、10 的分类，再检查条件顺序是否让后面的分支失效。", 15, 19);
        point(28, "循环结构", "基础",
                "用 for 逐条处理行程，列表记录每轮的当前值和累计量。把输入换成空列表，检查初始值与循环后的输出。", 15, 2);
        point(29, "range 与循环边界", "基础",
                "写出 range(2, 9, 3) 的全部取值。把起止位置对换后调整步长，再检查空区间和末项是否符合预期。", 28, 17);
        point(30, "while 与终止条件", "基础",
                "模拟不断读取输入直到收到退出标记的过程。标注每轮改变的状态，检查首次输入即退出与状态未更新的情况。", 27, 16);
        point(31, "break 与 continue", "基础",
                "扫描记录时跳过空行，遇到结束标记就停止。交换 break 和 continue 的位置，列出被遗漏或多处理的行。", 27, 28);
        point(32, "enumerate 与 zip", "基础",
                "用 enumerate 从 1 开始编号，再用 zip 配对站名和里程。故意少给一个里程值，检查默认截断会遗漏哪一站。", 23, 28);
        point(33, "列表推导式", "基础",
                "把逐项筛选有效时长并换算分钟的循环改写为列表推导式。用空列表、零值和重复值核对顺序与条数。", 27, 28);
        point(34, "字典计数", "基础",
                "用 counts.get(key, 0) 累加各线路出现次数。用第一次出现的编号和重复编号逐轮检查字典状态。", 24, 28);
    }

    private void programs() {
        unit(4, "函数与模块", "基础",
                "将重复的数据处理步骤封装为函数，约定参数和返回值，在独立模块与干净环境中重复调用。", 35, 36, 37, 38, 39, 40, 41, 42);
        point(35, "函数定义", "基础",
                "用 def 封装秒数换算，明确函数名、形参和 return。给出两组实参，检查调用者能否直接使用返回结果。", 1, 15);
        point(36, "参数传递与默认值", "基础",
                "分别用位置参数和关键字参数调用函数。连续调用带列表默认值的函数，再改为 None 并在函数内新建列表，检查状态是否残留。", 35, 26);
        point(37, "返回值与副作用", "基础",
                "比较只打印结果、返回新列表和直接修改输入的三种写法。分别检查调用表达式的值以及原始记录是否改变。", 35, 2);
        point(38, "名称与作用域", "基础",
                "在模块和函数内定义同名变量，逐行判断读取的是哪一个绑定。用显式参数替换对外部可变状态的依赖。", 35);
        point(39, "模块导入", "基础",
                "用 import 和 from … import 引入同一个函数，标出名称的来源。检查同名脚本是否遮蔽原本要导入的模块。", 13);
        point(40, "虚拟环境与依赖", "基础",
                "为分析项目建立 venv，核对 sys.executable 和包版本。换一个环境重新导入依赖，判断缺少的是包还是正确的解释器。", 39);
        point(41, "生成器与惰性求值", "进阶",
                "用 yield 逐条返回清洗后的记录，用 next 观察暂停点。连续两次遍历同一生成器，解释第二次为何没有剩余元素。", 28, 35);
        point(42, "排序键与匿名函数", "进阶",
                "用 sorted 的 key 和 lambda 按延误时长排序，再加入站名作为第二个排序键。核对同值记录的先后顺序。", 22, 35);

        unit(5, "对象与测试", "进阶",
                "把记录的状态与操作封装在对象中。用独立测试核查状态隔离、边界行为和接口约定。", 43, 44, 45, 46, 47, 48, 49, 50);
        point(43, "类与对象", "基础",
                "用 class 定义行程类型，创建两个实例。用 type 和 is 检查它们是否属于同一个类、是否引用同一个对象。", 35);
        point(44, "初始化与实例属性", "基础",
                "在 __init__ 中通过 self 保存线路编号和站点列表。分别给两个实例添加站点，核对各自的初始状态。", 43, 36);
        point(45, "实例方法", "进阶",
                "为行程对象编写计算时长的方法，说明 self 对应哪个实例。分别调用两个对象的方法，核对返回值与实例属性。", 44, 37);
        point(46, "类属性与共享状态", "进阶",
                "让两个对象先共用类上的列表，再改成各自的实例列表。比较原地追加与重新赋值，定位跨实例数据污染的来源。", 44);
        point(47, "继承与方法重写", "进阶",
                "用基类定义统一的费用接口，派生类重写计算规则。对相同输入调用不同对象，检查返回单位和边界约定是否一致。", 45);
        point(48, "对象组合", "进阶",
                "让分析器接收一个可替换的记录读取器，分别传入内存记录和文件读取器。检查汇总逻辑能否保持不变。", 45);
        point(49, "断言与边界样例", "基础",
                "为纯函数列出正常、临界和空输入的预期值。用 assert 验证结果，再故意改变判断条件，检查哪条断言首先失败。", 19, 35);
        point(50, "单元测试", "进阶",
                "用 unittest 将每个行为写成独立用例。对相同输入分别检查返回值、原记录是否改变和预期异常，确认测试不依赖执行顺序。", 49, 39);

        unit(6, "文件与异常", "基础",
                "从不同文件格式读入记录，识别编码和字段错误。为失败情况保留足够的信息，避免静默丢掉输入行。", 51, 52, 53, 3, 54, 55, 56, 57);
        point(51, "文件路径与编码", "基础",
                "用 pathlib.Path 检查工作目录和相对路径，明确文件的字符编码。分别排查路径不存在和文本解码失败两类问题。", 16, 39);
        point(52, "文本文件读写", "基础",
                "使用 with open 显式指定编码并逐行读取文本。比较写入模式 w 与追加模式 a，检查第二次运行后文件内容的变化。", 51, 28);
        point(53, "CSV 行与字段", "基础",
                "用 csv.reader 读取含逗号、引号和空字段的样例，与按逗号直接 split 的结果对照，核对每行的列数。", 20, 39);
        needs(3, 51, 53);
        point(54, "JSON 读写", "基础",
                "用 json.loads 将嵌套记录转为字典和列表，再用 json.dumps 写回。检查中文文本、布尔值与 null 的往返结果。", 2, 39);
        point(55, "异常处理", "基础",
                "对无法解析的数值捕获 ValueError，对缺失文件捕获 FileNotFoundError。区分可以记录后继续的情况与应中止的错误。", 56);
        point(56, "异常回溯", "基础",
                "从 traceback 的异常类型和报错行回看调用路径。用一条缺少字段的记录复现 KeyError，再缩小到最小失败输入。", 15, 24);
        point(57, "输入校验与抛出异常", "进阶",
                "在函数入口检查必需字段和取值范围，用 raise 提供包含字段名的错误信息。用无效记录确认异常能到达调用者。", 27, 35, 55);
    }

    private void data() {
        unit(7, "NumPy 数组运算", "基础",
                "把二维观测数据表示为数组，预测索引、广播和按轴运算的结果形状，并用小样本手算核对。", 58, 59, 60, 61, 62, 63, 64, 65);
        point(58, "数组运算", "基础",
                "用 np.array 构造行程时长数组，批量换算单位。比较列表乘以 2 与数组乘以 2，再逐项核对计算结果。", 17, 39);
        point(59, "数组形状与类型", "基础",
                "用 shape、ndim、size 和 dtype 描述两天三条线路的客流矩阵。对照一维数组与单列二维数组，写出每个轴的含义。", 2, 39);
        point(60, "数组索引与切片", "基础",
                "对二维 ndarray 分别取一个元素、一列和保留列维度的切片。比较 a[:, 0] 与 a[:, :1] 的形状。", 59, 21);
        point(61, "视图与副本", "进阶",
                "对比基本切片、整数数组索引和 copy 得到的结果。分别修改返回的数值数组，用原数组和 shares_memory 检验是否共享内存。", 60, 26);
        point(62, "形状变换与转置", "基础",
                "将六个观测值 reshape 为两行三列，再取转置。追踪同一个观测值的位置，说明为什么改变形状不能代替交换轴。", 59);
        point(63, "广播机制", "进阶",
                "从末轴对齐形状，检查对应维度是否相同或其中一个为 1。预测 (2, 3) 分别与 (3,) 和 (2, 1) 相加的结果。", 58, 59);
        point(64, "布尔掩码", "进阶",
                "用带括号的比较式和 & 构造数组掩码，筛选合理的时长。检查掩码形状与选中元素个数，区分逐元素判断和整体判断。", 59, 19);
        point(65, "按轴聚合", "进阶",
                "在行代表日期、列代表线路的矩阵上分别计算 sum(axis=0) 和 mean(axis=1)。说明每个结果保留的维度与单位。", 58, 59);

        unit(8, "Pandas 表格操作", "基础",
                "用 Series 与 DataFrame 表示带标签的数据。能够按标签或位置取数，并解释筛选、转换、排序及赋值后的变化。", 66, 4, 67, 5, 68, 69, 70, 71);
        point(66, "Series 与索引", "基础",
                "用车站编号做 Series 索引，分别查看 index、values 和 dtype。改变标签顺序，检查数值与车站的对应关系。", 2, 39);
        needs(4, 66);
        point(67, "标签与位置索引", "基础",
                "在非连续整数索引上比较 loc 和 iloc。用两种切片选择同一组行，核对标签切片与位置切片的结束边界。", 4, 21);
        needs(5, 4, 19);
        point(68, "类型转换", "基础",
                "区分 astype 的类型声明与 to_numeric 的数值解析。把无法解析的内容标为缺失时，保留原列并列出失败样例。", 4, 18);
        point(69, "数据排序", "基础",
                "用 sort_values 按线路升序、时长降序排列，再显式指定并列值的次序。比较排序前后的原索引与 reset_index 后的新索引。", 4);
        point(70, "标签对齐与赋值", "进阶",
                "向数据框赋入顺序不同的 Series，按标签预测每行接收的值。用一次 loc 选择和赋值修改目标行，复核未选中的记录。", 67);
        point(71, "日期解析与时间差", "进阶",
                "用 to_datetime 指定日期格式并记录解析失败的行。计算跨午夜行程时用 total_seconds 检验时长是否包含完整天数。", 68);

        unit(9, "数据清洗与连接", "进阶",
                "先核实每行代表的对象，再处理空值、重复、键格式和表间匹配。要求每项清洗决定都能追溯到原记录。", 6, 72, 73, 8, 74, 7, 75, 76);
        needs(6, 4);
        point(72, "文本清洗", "基础",
                "用 Series.str.strip 和统一大小写处理线路编号。保留清洗前的字段，检查哪些不同编号被合并为同一个值。", 4, 20);
        point(73, "记录粒度与业务键", "进阶",
                "对行程表和告警表各写一句“每行代表什么”。检查候选键是否非空且唯一，找出一条线路同日多次发车的反例。", 4);
        needs(8, 73);
        point(74, "表连接", "进阶",
                "用 merge 比较内连接、左连接和外连接保留的记录。给左右表各加一条未匹配记录，检查 indicator 标记与预期是否一致。", 73);
        needs(7, 3, 74);
        point(75, "连接基数与校验", "进阶",
                "同一键在左右表各出现两次和三次时，手算该键的六对匹配。用 validate='many_to_one' 检出右表键重复，并单独检查空键互配。", 74);
        point(76, "分表纵向拼接", "进阶",
                "用 concat 纵向合并两个月份的数据，检查异名列、重复索引和新增缺失值。保留月份来源并核对总行数。", 4);
    }

    private void interpretation() {
        unit(10, "数据汇总与统计", "进阶",
                "选定分组维度和统计口径，把明细还原成能复核的汇总。用分布与样本量解释不同统计量的差异。", 9, 77, 78, 79, 80, 81, 82, 83);
        needs(9, 4);
        point(77, "数据透视", "进阶",
                "按线路和时段生成交叉表。给同一组合加入第二条记录，比较 pivot 对重复组合的限制和 pivot_table 的显式聚合规则。", 9);
        point(78, "宽长表转换", "进阶",
                "使用 melt 把各月份列转换为月份与客流两列，保留站点编号。核对转换后的行数、原缺失值和可用于还原宽表的键。", 4);
        point(79, "均值与中位数", "基础",
                "在一组通勤时长中加入一条极长行程，手算均值和中位数的变化。说明两者分别适合回答什么问题。", 17, 2);
        point(80, "分位数与异常值", "进阶",
                "用四分位数和四分位距描述时长分布。标出超过 1.5 倍四分位距围栏的观测，再回看原记录判断是否应保留。", 79);
        point(81, "方差与标准差", "进阶",
                "构造均值相同、波动不同的两组客流，比较方差和标准差。对同一数组改变 ddof，核对分母及标准差的单位。", 79);
        point(82, "相关性与因果", "进阶",
                "计算客流与延误的 Pearson 相关系数并报告有效样本对数。按时段分层后再次比较，解释混杂因素如何限制因果判断。", 81, 4);
        point(83, "时间重采样", "进阶",
                "用带时间索引的记录 resample 到日或周，区分总客流与平均时长的聚合方式。检查跨日边界和无记录日期。", 71, 9);

        unit(11, "图形表达", "进阶",
                "针对比较、变化、关联与分布选择图形。让读者能从图题、坐标轴、单位和样本范围还原图中的数值。", 84, 85, 86, 87, 88, 89, 90, 12);
        point(84, "图窗与坐标轴", "基础",
                "用 Matplotlib 的 plt.subplots 创建 Figure 和 Axes。在两个子图中分别设置标题与轴标签，指出每次调用改变的是哪一幅图。", 39);
        point(85, "柱状图", "基础",
                "用 bar 比较各线路记录数，确认每根柱对应的类别和单位。用零基线核对高度比例，并检查长标签是否重叠。", 84, 9);
        point(86, "折线图", "基础",
                "先按日期排序，再用 plot 绘制每日客流。对缺测日期分别尝试补入缺失标记和直接连线，解释读者会看到的差异。", 84, 69);
        point(87, "散点图", "进阶",
                "用 scatter 展示每次行程的距离和时长。调低点的不透明度以识别重叠，再按车辆类型比较分组趋势。", 84, 4);
        point(88, "直方图", "基础",
                "用 hist 绘制同一批行程时长，分别设置两种组距。比较峰的位置与分布形态，说明纵轴表示频数还是密度。", 84, 79);
        point(89, "箱线图", "进阶",
                "用 boxplot 比较各线路时长的中位数与四分位距。核对须线所到的观测值，并回查单独标出的离群点。", 84, 80);
        point(90, "图例与图表导出", "基础",
                "为系列添加图例和可区分的线型，用 savefig 导出。按目标尺寸重新打开，检查中文字体、标签裁切和打印可读性。", 84);
        needs(12, 9, 84);

        unit(12, "综合分析项目", "综合",
                "围绕行程与告警提出可检验的问题，交付清洗记录、连接核对表、图形和可复现的解释，并说明结论的适用范围。", 91, 92, 93, 10, 11, 94, 95, 96);
        point(91, "问题定义与指标口径", "综合",
                "把“哪条线路更常告警”改写为可计算的指标。区分告警总数、发生告警的行程数和每百次行程告警数，说明零分母如何处理。", 73, 17);
        point(92, "样本覆盖与偏差", "综合",
                "把计划覆盖的线路和日期与实际观测对照，比较各组缺报比例。说明缺少高峰时段数据可能如何影响线路排名。", 91, 6);
        point(93, "行级溯源与对账", "综合",
                "给行程和告警分配来源行号，在合并结果中列出匹配对、遗漏和重复匹配。构造总行数相同但对应关系错误的例子。", 7, 75);
        needs(10, 7, 6, 49);
        needs(11, 93);
        point(94, "缺失策略敏感性分析", "综合",
                "分别在排除缺报记录和保留未知类别两种规则下重算分组指标。报告分母变化，指出哪些排序会随处理规则改变。", 6, 9, 91);
        point(95, "可复现分析流程", "综合",
                "使用固定样例、相对路径、依赖版本和运行说明，在新环境中从头执行分析。用独立测试比较关键汇总表及输入记录数。", 14, 40, 50);
        point(96, "结论表达与局限", "综合",
                "用一张图和一张核对表回答最初的问题。给出样本范围、指标分母和一条可能改变结论的反例，区分观测结果与待验证解释。", 92, 12, 10);
    }

    private void connections() {
        // Lateral comparisons support exploration without extending compulsory learning paths.
        related(1, 59, 68);
        related(2, 4);
        related(3, 52, 54);
        related(5, 64);
        related(6, 7, 68);
        related(7, 8);
        related(9, 11, 34, 65);
        related(16, 20);
        related(18, 55);
        related(25, 73);
        related(27, 5);
        related(29, 32);
        related(32, 74);
        related(33, 41);
        related(38, 46);
        related(42, 69);
        related(47, 48);
        related(57, 49);
        related(62, 78);
        related(63, 70);
        related(71, 86);
        related(74, 76);
        related(77, 78);
        related(82, 87);
        related(88, 89);
        related(93, 10);
        related(94, 92);
        explains(11, 8);
        explains(26, 46);
        explains(75, 7);
        explains(83, 86);
        applies(18, 3);
        applies(30, 57);
        applies(31, 52);
        applies(37, 50);
        applies(41, 52);
        applies(48, 95);
        applies(53, 76);
        applies(65, 81);
        applies(72, 7);
        applies(83, 92);
        applies(85, 12);
        applies(86, 12);
        applies(90, 96);
        applies(11, 96);
    }

    private void related(int source, int... targets) {
        for (int target : targets) links.add(new Link(source, target, "RELATED"));
    }
    private void explains(int source, int target) { links.add(new Link(source, target, "EXPLAINS")); }
    private void applies(int source, int target) { links.add(new Link(source, target, "APPLIES_TO")); }
}
