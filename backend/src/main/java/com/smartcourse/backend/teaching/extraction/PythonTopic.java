package com.smartcourse.backend.teaching.extraction;

import java.util.regex.Pattern;

/** Local course vocabulary. Each topic needs a literal mention or a matching code span to appear. */
enum PythonTopic {
    TYPES("变量与类型", "入门", "说明变量绑定的值和类型，区分数字与带前导零的文本。",
            "变量|数据类型|布尔值", "(?:int|float|str|bool|type|isinstance)\\s*\\("),
    TEXT("字符串处理", "入门", "预测切片、拆分或替换前后的文本，检查空字符串。",
            "字符串|文本拆分", "\\.(?:strip|split|join|replace|startswith|endswith)\\s*\\("),
    COLLECTIONS("列表与字典", "入门", "用索引或键读取记录，比较原地更新与创建副本。",
            "列表(?!推导|解析式)|字典|键值对", "(?:(?:list|dict|\\.append|\\.items|\\.keys|\\.values)\\s*\\(|^\\s*\\w+\\s*=\\s*[\\[{])"),
    BRANCH("条件分支", "入门", "给出刚好落在阈值两侧的输入，分别预测会进入哪个分支。",
            "分支结构|条件语句|条件判断|条件分支", "(?:if|elif)\\s+[^:]{1,140}:"),
    LOOP("循环结构", "基础", "逐轮追踪迭代变量，用空输入验证循环边界。",
            "循环|迭代语句", "(?:for\\s+[^:]{1,80}?\\s+in\\s+[^:]{1,100}|while\\s+[^:]{1,120}):"),
    COMPREHENSION("列表推导式", "基础", "把推导式展开为循环，比较保留的元素与顺序。",
            "列表推导|列表解析式", "\\[[^\\]]{1,96}?\\sfor\\s+\\w+\\s+in\\s+[^\\]]{1,120}\\]"),
    FUNCTION("函数定义", "基础", "说明参数、返回值及副作用，给出一次独立调用。",
            "定义函数|函数定义|函数参数|返回值", "def\\s+[\\p{L}_][\\p{L}\\d_]*\\s*\\("),
    EXCEPTION("异常处理", "基础", "识别会触发异常的输入，比较捕获与继续抛出的结果。",
            "异常处理|捕获异常|异常捕获", "(?:try|except(?:\\s+[^:]{1,80})?|finally)\\s*:|raise\\s+\\w+"),
    OBJECT("类与对象", "进阶", "说明实例属性如何变化，用两个实例检查是否误共享状态。",
            "面向对象|类与对象|类的定义|实例属性", "class\\s+\\w+(?:\\([^)]{0,90}\\))?\\s*:"),
    MODULE("模块导入", "基础", "区分包名、别名与本地变量，解释名称来自哪个模块。",
            "模块导入|导入模块|包与模块", "(?:from\\s+[.\\w]+\\s+)?import\\s+[.\\w]+"),
    FILE("文件读取", "基础", "核对分隔符、编码和字段类型，比较预期与实际读取的列。",
            "文件读取|读取文件|读取表格|读入数据", "(?:read_csv|read_excel|read_json|read_table|read_parquet|open)\\s*\\("),
    ARRAY("数组运算", "基础", "检查数组的形状、元素类型与逐元素计算的结果。",
            "数组运算|多维数组|NumPy 数组", "(?:np|numpy)\\.(?:array|arange|ones|zeros|linspace|asarray)\\s*\\("),
    FRAME("数据框", "基础", "区分行索引、列标签和业务主键，核对行列数和类型。",
            "数据框|数据帧|DataFrame", "DataFrame\\s*\\(|\\.(?:dtypes|iloc|loc|columns)\\b"),
    FILTER("条件筛选", "基础", "解释布尔条件如何选择记录，检查等号、括号和缺失值。",
            "条件筛选|布尔索引|按条件过滤", "\\.(?:query|isin|between)\\s*\\("),
    MISSING("缺失值", "进阶", "对比保留、填充和丢弃空值对统计结果的影响。",
            "缺失值|缺失数据|缺测|空值处理", "\\.(?:isna|notna|fillna|dropna|isnull|notnull|ffill|bfill)\\s*\\(|pd\\.NA\\b"),
    CAST("类型转换", "基础", "检查转换失败的值，说明日期、数值和文本的表示差异。",
            "类型转换|转换类型|日期解析", "(?:astype|to_datetime|to_numeric)\\s*\\("),
    SORT("数据排序", "基础", "检查升降序和并列值，区分排序与重置索引。",
            "排序|升序|降序", "(?:sorted|sort_values|sort_index)\\s*\\("),
    DEDUP("数据去重", "进阶", "先说明一条记录代表什么，再确定判断重复的字段与保留规则。",
            "去重|重复记录|重复数据", "\\.(?:drop_duplicates|duplicated)\\s*\\("),
    MERGE("表连接", "进阶", "核对匹配键和连接方式，用来源行验证记录的去留。",
            "表连接|合并表格|表合并|内连接|左连接|右连接|外连接", "merge\\s*\\("),
    MULTI("多键连接", "进阶", "只改变一个匹配字段，用两组数据检验行数相同是否仍会错配。",
            "多键连接|多键合并|双键连接|复合键连接", "merge\\s*\\("),
    GROUP("分组聚合", "进阶", "核对每组记录数、非空计数和唯一值个数的差异。",
            "分组聚合|分组统计|分组汇总|按组统计", "\\.(?:groupby|agg|aggregate)\\s*\\("),
    PIVOT("数据透视", "进阶", "指定行列维度和聚合规则，检验一组中出现重复值时的结果。",
            "数据透视|透视表|宽长表转换", "(?:pivot_table|pivot|melt|unstack)\\s*\\("),
    TEST("结果校验", "综合", "用边界输入和反例检验断言是否能发现错误。",
            "断言|结果校验|结果验证|单元测试|边界测试", "assert\\b|(?:assert_frame_equal|assert_series_equal|assertEqual)\\s*\\("),
    PLOT("数据可视化", "综合", "解释图形选择、坐标轴和统计口径，检查缺失数据造成的偏差。",
            "可视化|柱状图|折线图|散点图|直方图", "(?:plt|sns|ax)\\.(?:scatter|hist|bar|plot|lineplot|heatmap)\\s*\\(|\\.plot\\s*\\("),
    ANALYSIS("告警分析", "综合", "逐条追踪告警编号，核对错配、遗漏及它们对业务结论的影响。",
            "告警分析|分析告警", "(?!)");

    final String title;
    final String difficulty;
    final String description;
    final Pattern mention;
    final Pattern operation;

    PythonTopic(String title, String difficulty, String description, String mention, String operation) {
        this.title = title;
        this.difficulty = difficulty;
        this.description = description;
        this.mention = Pattern.compile(Pattern.quote(title) + "|" + mention, Pattern.CASE_INSENSITIVE);
        this.operation = Pattern.compile("(?:(?=\\.)|(?<![a-zA-Z0-9_]))(?:" + operation + ")");
    }

    String code() { return "LOCAL-" + name(); }
}
