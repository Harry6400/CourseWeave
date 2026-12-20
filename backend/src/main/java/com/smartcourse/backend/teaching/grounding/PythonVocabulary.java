package com.smartcourse.backend.teaching.grounding;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Search facets shared by teacher goals and quoted Python examples. No inference of program results. */
final class PythonVocabulary {
    private static final Pattern REMOVE = Pattern.compile("删除|去掉|移除|丢弃|剔除");
    private static final Pattern KEEP = Pattern.compile("\\bkeep\\s*=\\s*['\"](first|last)['\"]");
    private static final Pattern COMPOSITE = Pattern.compile(
            "(?:双|多|复合|联合)键|(?:两|多|多个|两个)(?:列|字段)|\\b(?:on|left_on|right_on)\\s*=\\s*\\[[^,\\]]{1,60},\\s*[^,\\]\\s]");
    private static final List<List<String>> CONCEPTS = List.of(
            List.of("空值", "空键", "缺失", "缺测", "缺漏", "空单元格", "nan", "isna", "dropna", "fillna", "none"),
            List.of("填补", "填充", "补零", "插补", "fillna", "ffill", "bfill"),
            List.of("检测空值", "判空", "isna", "isnull", "notna", "notnull"),
            List.of("重复", "去重", "duplicated", "drop_duplicates"),
            List.of("去重", "剔除重复", "删除重复", "drop_duplicates"),
            List.of("标记重复", "找出重复", "识别重复", "duplicated"),
            List.of("唯一", "is_unique", "nunique"),
            List.of("连接", "合并", "关联两表", "拼表", "merge", "join"),
            List.of("合并来源", "记录来源", "匹配来源", "indicator", "_merge"),
            List.of("分组", "按组", "groupby"),
            List.of("聚合", "汇总", "agg", "aggregate"),
            List.of("均值", "平均", "mean"),
            List.of("最大值", "峰值", "max"),
            List.of("最小值", "min"),
            List.of("中位数", "median"),
            List.of("保留末条", "保留最后一条", "保留最后条"),
            List.of("保留首条", "保留第一条"),
            List.of("求和", "合计", "sum"),
            List.of("去重计数", "不同值个数", "nunique"),
            List.of("校验", "校核", "验证", "断言", "validate", "assert"),
            List.of("类型", "dtype", "astype", "dtypes"),
            List.of("筛选", "过滤", "filter", "query"),
            List.of("排序", "升序", "降序", "sort_values", "sorted"),
            List.of("读取", "读入", "加载", "read_csv", "read_excel"),
            List.of("工作表", "sheet_name", "read_excel"),
            List.of("编码", "encoding"),
            List.of("可视化", "绘图", "画图", "matplotlib", "plot"));

    static void expand(String text, Map<String, Integer> terms) {
        for (var concept : CONCEPTS) {
            for (String alias : concept) {
                if (alias.charAt(0) < 128 ? terms.containsKey(alias) : text.contains(alias)) {
                    terms.put("~" + concept.get(0), 1);
                    break;
                }
            }
        }
        // Bind the action to its object. "删除" alone does not imply removing missing data.
        if (terms.containsKey("~空值") && (terms.containsKey("dropna") || REMOVE.matcher(text).find())) {
            terms.put("~删除空值", 1);
        }
        if (terms.containsKey("~连接") && COMPOSITE.matcher(text).find()) terms.put("~多键连接", 1);
        if (terms.containsKey("drop_duplicates")) {
            var keep = KEEP.matcher(text);
            if (keep.find()) terms.put(keep.group(1).equals("first") ? "~保留首条" : "~保留末条", 1);
        }
    }

    private PythonVocabulary() {}
}
