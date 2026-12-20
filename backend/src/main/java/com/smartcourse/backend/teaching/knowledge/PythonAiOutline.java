package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.teaching.knowledge.PythonMap.Definition;
import com.smartcourse.backend.teaching.knowledge.PythonMap.Link;
import com.smartcourse.backend.teaching.knowledge.PythonMap.Topic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Append by stable topic code so that the original 108 preview IDs and all lesson codes stay intact.
 * Curriculum references, not sources attributed to any teacher or class:
 * https://scikit-learn.org/stable/common_pitfalls.html
 * https://scikit-learn.org/stable/modules/model_evaluation.html
 * https://www.sbert.net/examples/sentence_transformer/applications/semantic-search/README.html
 * https://arxiv.org/abs/2005.11401
 */
final class PythonAiOutline {
    private final List<Topic> topics = new ArrayList<>();
    private final List<Link> links = new ArrayList<>();
    private final Map<String, Integer> positions = new HashMap<>();

    static Definition extend(Definition core) {
        var plan = new PythonAiOutline();
        core.topics().forEach(plan::append);
        plan.links.addAll(core.links());
        plan.prediction();
        plan.retrieval();
        return new Definition(List.copyOf(plan.topics), List.copyOf(plan.links));
    }

    private int append(Topic topic) {
        int id = topics.size() + 1;
        if (positions.putIfAbsent(topic.code(), id) != null)
            throw new IllegalArgumentException("重复课程编码 " + topic.code());
        topics.add(topic);
        return id;
    }

    private int id(String code) {
        Integer position = positions.get(code);
        if (position == null) throw new IllegalArgumentException("课程缺少先修或关联点 " + code);
        return position;
    }

    private void point(int unit, String code, String title, String difficulty, String task, String... before) {
        int target = append(new Topic(code, title, difficulty, task));
        links.add(new Link(unit, target, "CONTAINS"));
        for (String prior : before) links.add(new Link(id(prior), target, "PREREQUISITE"));
    }

    private void prediction() {
        int unit = append(new Topic("PU13", "机器学习与预测", "进阶",
                "用 Python 预测下一班车是否发生延误告警。按时间留出测试集，比较模型与简单规则，交付误报、漏报清单及阈值选择依据。"));
        point(unit, "AI01", "特征与标签", "基础",
                "以发车时刻为界，从行程字典构造特征 X 和告警标签 y。标出每个字段何时可知，解释实际到达时间为何不能作输入。", "PY91");
        point(unit, "AI02", "训练集与测试集", "基础",
                "将班次按发车时间排序，依次划出训练集、验证集和测试集。用断言检查时间边界，说明随机打乱可能泄露哪些未来信息。", "AI01", "PY71");
        point(unit, "AI03", "数据泄漏与预处理", "进阶",
                "仅用训练段估计填补值，给后续班次应用同一个规则。再试一次全量填补，比较结果，解释 scikit-learn 的 fit 和 transform 分别放在哪里。", "AI02");
        point(unit, "AI04", "多数类基线", "基础",
                "用训练标签中的多数类作为恒定预测。计算在验证集上的正确率和漏报数，说明为什么高正确率仍可能漏掉全部告警。", "AI02", "PY79");
        point(unit, "AI05", "最近邻分类", "进阶",
                "用 Python 计算班次间的距离，选取最近的三个训练样本投票。再用 KNeighborsClassifier 核对，改变特征单位后讨论为何需要缩放。", "AI03", "PY58");
        point(unit, "AI06", "混淆矩阵", "进阶",
                "把告警当作正类，逐行比对预测与真实标签。用同一份验证集比较最近邻和多数类基线，分别列出误报与漏报的班次。", "AI05", "AI04");
        point(unit, "AI07", "精确率与召回率", "进阶",
                "从混淆矩阵计算查准率和查全率。分别回答发出的告警有几条属实、真实告警有几条被发现，并处理分母为零的情况。", "AI06");
        point(unit, "AI08", "分类阈值与误差分析", "综合",
                "给漏报和误报设置不同代价。仅用验证集比较候选阈值，固定方案后在测试集核验一次，按线路汇报错例和样本量。", "AI07", "PY92");
        links.add(new Link(id("PY94"), id("AI03"), "RELATED"));
        links.add(new Link(id("PY85"), id("AI08"), "APPLIES_TO"));
    }

    private void retrieval() {
        int unit = append(new Topic("PU14", "大模型与检索问答", "综合",
                "用 Python 为课程讲义搭建可追溯的问答流程。从分段、向量检索到组装提示词，使用固定模型回复练习核查出处和无证据时的处理。"));
        point(unit, "AI09", "文本分块与来源编号", "基础",
                "按段落切分两份模拟讲义，保留文档编号和原始段落号。检查空段、重复句及跨段定义对后续引用的影响。", "PY72");
        point(unit, "AI10", "向量嵌入", "进阶",
                "把同一编码器给出的示例向量按行组成矩阵。检查问题和文档向量维度，解释为什么维度相同也不能随意混用两个模型的坐标。", "PY59");
        point(unit, "AI11", "余弦相似度", "进阶",
                "用点积和向量长度计算查询与文档的方向相似度。手算两个小例子，用 Python 验证缩放不改变结果并处理零向量。", "AI10");
        point(unit, "AI12", "语义检索与 Top-K", "进阶",
                "对每个讲义片段打分，按相似度和片段编号稳定排序。对比取前一条和前三条的证据覆盖，并说明分数高为什么不等于答案正确。", "AI09", "AI11");
        point(unit, "AI13", "提示词与结构化输出", "基础",
                "为讲义问答分别写清任务、材料和返回字段。解析一段固定的 JSON 回复，检查答案类型和来源编号列表，记录不合格式的回复。", "PY54");
        point(unit, "AI14", "检索增强生成 RAG", "综合",
                "把检索得到的片段编号和原文放进提示词。对同一问题比较有材料和无材料的模拟回答，指出哪一步检索、哪一步生成。", "AI12", "AI13");
        point(unit, "AI15", "引文核验与拒答", "综合",
                "逐条检查模型返回的来源编号、引用原句和结论。区分编号不存在、原文不支持和缺少证据，给无法核实的问题返回明确提示。", "AI14", "PY57");
        point(unit, "AI16", "问答回归测试", "综合",
                "用可回答、缺证据和同名干扰三类问题建立小型测试集。分别记录检索命中、引文正确和合理拒答，比较调整分块前后的失败样例。", "AI15", "PY93");
        links.add(new Link(id("PY95"), id("AI16"), "APPLIES_TO"));
        links.add(new Link(id("AI07"), id("AI16"), "RELATED"));
    }
}
