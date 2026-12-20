package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.extraction.PythonOperation;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Ranked;
import java.text.Normalizer;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Pattern;
import static com.smartcourse.backend.teaching.extraction.PythonOperation.*;

/** Browsing and choosing a passage have different costs. Never infer a choice from rank or file ID. */
final class EvidenceSelection {
    record Choice(int index, String note) {}
    private record Rule(PythonOperation operation, Pattern cue) {
        Rule(PythonOperation operation, String cue) { this(operation, Pattern.compile(cue)); }
    }
    private static final Pattern UNCERTAIN = Pattern.compile("不|(?<!识)别[再做求用]|无需|禁止|避免|而非|排除|对比|比较|区分|\\bnot\\b");
    private static final Pattern ALL_DUPLICATES = Pattern.compile("keep\\s*=\\s*false|标记(?:全部|所有)重复");
    private static final Pattern GROUP = Pattern.compile("分组|按组|\\bgroupby\\b|按.{1,12}(?:求和|合计|平均|均值|中位数|峰值|最[大小]值)");
    private static final Pattern MODIFIED_STATISTIC = Pattern.compile("加权|滚动|移动平均|滑动|累计|累积|指数平滑|\\b(?:rolling|expanding|weighted)\\b");
    private static final Pattern TWO_KEYS = Pattern.compile("双键|两列|两字段");
    private static final Pattern COLUMN = Pattern.compile("['\"`‘“]([\\p{L}_][\\p{L}\\p{N}_]{0,63})['\"`’”]");
    private static final Pattern IDENTIFIER = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_]*");
    private static final Pattern HAN = Pattern.compile("\\p{IsHan}{3,}");
    private static final Pattern JOIN_MODE = Pattern.compile("[左右内外](?:侧|表|部|联)?(?:连接|合并)|\\b(?:left|right|inner|outer|cross|how)\\b");
    private static final List<Rule> RULES = List.of(
            new Rule(SUM, "求和|合计|\\bsum\\b"),
            new Rule(MEAN, "平均|均值|\\bmean\\b"),
            new Rule(MAX, "最大值|峰值|\\bmax\\b"),
            new Rule(MIN, "最小值|\\bmin\\b"),
            new Rule(MEDIAN, "中位数|\\bmedian\\b"),
            new Rule(IS_MISSING, "(?:检测|判断|检查)(?:空值|缺失)|判空|\\b(?:isna|isnull)\\b"),
            new Rule(DROP_MISSING, "(?:删除|去掉|移除|丢弃|剔除).{0,16}(?:缺失|空值|缺测)|\\bdropna\\b"),
            new Rule(FILL_ZERO, "(?:用|以)(?:零|0)填|(?:填充|填补|补成|填为|补)(?:零|0)(?![.0-9])|\\bfillna\\(0\\)"),
            new Rule(FORWARD, "向前填充|前向填充|\\bffill\\b"),
            new Rule(BACKWARD, "向后填充|后向填充|\\bbfill\\b"),
            new Rule(MARK_DUPLICATES, "(?:标记|识别|找出)(?:全部|所有)?重复|\\bduplicated\\b"),
            new Rule(KEEP_FIRST, "(?:去重|重复).{0,12}保留(?:首|第一)条|\\bkeep\\s*=\\s*['\"]first['\"]"),
            new Rule(KEEP_LAST, "(?:去重|重复).{0,12}保留(?:末|最后一?)条|\\bkeep\\s*=\\s*['\"]last['\"]"),
            new Rule(MULTIPLE_KEYS, "(?:(?:双|多|联合|复合)键|(?:两|多)(?:列|字段)).{0,8}(?:合并|连接|merge)"));

    record Candidate(Ranked ranked, PythonOperation.Example example) {}
    private record Intent(PythonOperation operation, boolean grouped, boolean markAll, boolean exactlyTwo) {
        boolean matches(PythonOperation.Example example) {
            return operation == example.operation() && (!grouped || example.grouped()) &&
                    (!markAll || example.markAll()) && (!exactlyTwo || example.keyCount() == 2);
        }
    }

    static List<Candidate> inspect(List<Ranked> ranked) {
        return ranked.stream().map(item -> new Candidate(item, example(item.passage()))).toList();
    }

    private static PythonOperation.Example example(Passage passage) {
        return PythonOperation.read(passage.quote(), passage.context());
    }

    static Choice choose(List<Candidate> candidates, String goal, boolean partial, List<Passage> pool) {
        if (partial) return new Choice(-1, "本次检索不完整，未自动勾选。");
        if (goal.isBlank()) return new Choice(-1, "");
        String text = Normalizer.normalize(goal, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        var operations = RULES.stream().filter(rule -> rule.cue().matcher(text).find()).toList();
        if (operations.size() != 1 || UNCERTAIN.matcher(text).find())
            return new Choice(-1, "无法确定单一操作，请对照目标手动勾选。");
        var operation = operations.get(0).operation();
        if (MODIFIED_STATISTIC.matcher(text).find() || operation == MULTIPLE_KEYS && JOIN_MODE.matcher(text).find())
            return new Choice(-1, "目标包含尚未核实的计算或连接方式，请核对参数后手动勾选。");
        var intent = new Intent(operation, GROUP.matcher(text).find(), ALL_DUPLICATES.matcher(text).find(),
                operation == MULTIPLE_KEYS && TWO_KEYS.matcher(text).find());
        int found = -1;
        for (int i = 0; i < candidates.size(); i++) {
            var item = candidates.get(i).ranked();
            var example = candidates.get(i).example();
            if (!item.passage().direct() || !item.lexicalMatch() || !intent.matches(example)) continue;
            if (found >= 0) return new Choice(-1, "有多条引文符合操作，请核对资料和参数后手动勾选。");
            found = i;
        }
        if (found < 0) return new Choice(-1, "未核实与目标操作及参数相符的直接引文，请阅读原文后手动勾选。");
        String subject = operations.get(0).cue().matcher(text).replaceAll(" ");
        if (conflictingSubject(candidates.get(found).ranked().passage(), goal, subject, pool))
            return new Choice(-1, "操作相符，仍需核实目标字段或关联知识点，请核对原文后手动勾选。");
        // The first page collapses identical quotations and caps the ranked list at 12.
        // Neither limit may turn several possible sources into one apparent match.
        int matching = 0;
        for (var other : pool) {
            if (!other.direct() || !intent.matches(example(other))) continue;
            if (++matching > 1)
                return new Choice(-1, "资料中多处出现此操作。相同引文已合并，最多显示 12 条，请核对来源后手动勾选。");
        }
        return new Choice(found, candidates.get(found).example().adjacentDefinition()
                ? "按同一片段上一行的列表赋值推测使用多键，请打开上下文核对字段和执行顺序。"
                : "已按原文中的操作预选一条，请核对字段和上下文。");
    }

    // Only veto a suggestion. A shared phrase or identifier alone cannot select a passage.
    private static boolean conflictingSubject(Passage candidate, String goal, String subject, List<Passage> pool) {
        var columns = COLUMN.matcher(goal);
        var identifiers = new HashSet<String>();
        var tokens = IDENTIFIER.matcher(candidate.quote());
        while (tokens.find()) identifiers.add(tokens.group());
        while (columns.find()) if (!identifiers.contains(columns.group(1))) return true;

        // If a three-character phrase names another selected topic, an operation on an unrelated
        // field cannot stand in for that topic. Compare the whole pool, including off-page topics.
        var phrases = new HashSet<String>();
        var runs = HAN.matcher(subject);
        while (runs.find()) {
            for (int i = runs.start(); i + 3 <= runs.end(); i++) {
                var phrase = subject.substring(i, i + 3);
                if (!candidate.topic().contains(phrase) && !candidate.quote().contains(phrase)) phrases.add(phrase);
            }
        }
        if (phrases.isEmpty()) return false;
        var seen = new HashSet<Long>();
        for (var other : pool) {
            if (!other.direct() || other.nodeId() == candidate.nodeId() || !seen.add(other.nodeId())) continue;
            for (int i = 0; i + 3 <= other.topic().length(); i++)
                if (phrases.contains(other.topic().substring(i, i + 3))) return true;
        }
        return false;
    }

    private EvidenceSelection() {}
}
