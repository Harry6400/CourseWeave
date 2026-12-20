package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.extraction.PythonOperation;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Ranked;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.smartcourse.backend.teaching.extraction.PythonOperation.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Frozen before the first run. Synthetic, teacher-reviewed passages at the input to the same
 * rank / inspect / choose pipeline as EvidenceSearch. No model, database or extraction step.
 * The gold labels include the requested column, grouping and parameters, not just the operation.
 * Preserve misses in this diagnostic benchmark and use separate material for development. */
class PotteryNotebookHoldoutTest {
    private record Cell(int id, long node, String topic, String code, PythonOperation operation) {
        Passage passage() {
            return new Passage(93, 1, 0, "陶艺工坊窑次质检.ipynb", node, topic, code,
                    "单元格 " + id, null, node != 1, id, code);
        }
    }

    private static final List<Cell> BOOK = List.of(
            new Cell(1, 1, "读取窑次记录", "ware = pd.read_csv('kilns.csv')", null),
            new Cell(2, 2, "釉层厚度", "ware['glaze_mm'].isnull()", IS_MISSING),
            new Cell(3, 2, "釉层厚度", "ware.dropna(subset=['glaze_mm'])", DROP_MISSING),
            new Cell(4, 3, "瑕疵记录", "ware.cracks.fillna(value=0)", FILL_ZERO),
            new Cell(5, 4, "逐次登记", "log.kiln.ffill()", FORWARD),
            new Cell(6, 4, "逐次登记", "log.artist.bfill()", BACKWARD),
            new Cell(7, 5, "器物编号核查", "ware.duplicated(subset=['serial'], keep=False)", MARK_DUPLICATES),
            new Cell(8, 5, "器物编号核查", "ware.drop_duplicates('serial', keep='last')", KEEP_LAST),
            new Cell(9, 6, "窑次概览", "ware.groupby('kiln')['cracks'].sum()", SUM),
            new Cell(10, 6, "窑次概览", "ware.groupby('kiln')['glaze_mm'].median()", MEDIAN),
            new Cell(11, 6, "窑次概览", "ware.groupby('kiln').weight_g.agg('mean')", MEAN),
            new Cell(12, 7, "器形与重量", "ware.groupby('shape').weight_g.max()", MAX),
            new Cell(13, 7, "器形与重量", "ware.weight_g.min()", MIN),
            new Cell(14, 8, "装窑清单", "ware.merge(shelf, on=['kiln', 'serial'])", MULTIPLE_KEYS),
            new Cell(15, 8, "装窑清单", "ware.merge(glazes, on=['kiln', 'serial', 'coat'])", MULTIPLE_KEYS),
            new Cell(16, 9, "验收标准", "print('ware.glaze_mm.max()')", null),
            new Cell(17, 10, "窑炉能耗", "meter.kwh.mean()", MEAN),
            new Cell(18, 10, "窑炉能耗", "archive['kwh'].mean()", MEAN),
            new Cell(19, 11, "配方代号", "mix.drop_duplicates('recipe', keep='first')", KEEP_FIRST));

    // Zero requires manual review. The reason codes distinguish ambiguous, missing and indirect evidence.
    private record Goal(int cell, String request, String reason) {
        Goal(int cell, String request) { this(cell, request, "unique"); }
    }
    private static final List<Goal> GOLD = List.of(
            new Goal(2, "找出釉层厚度为空的标记"),
            new Goal(3, "去掉没有填写釉层厚度的作品"),
            new Goal(4, "缺少的裂纹数用零填充"),
            new Goal(5, "用上一行的窑号填补空格"),
            new Goal(6, "作者一栏向后填充"),
            new Goal(7, "标记所有重复的器物编号"),
            new Goal(8, "同一器物编号出现几次就只保留最后一条"),
            new Goal(9, "按窑号合计裂纹数"),
            new Goal(10, "分组求出每窑釉层厚度的中位数"),
            new Goal(11, "按窑号分组求作品重量的均值"),
            new Goal(12, "各器形最重的作品有多重"),
            new Goal(13, "全部陶器重量的最小值"),
            new Goal(14, "按窑号和器物编号两列合并搁板位置"),
            new Goal(15, "窑号、器物编号、涂层序号三字段合并釉料表"),
            new Goal(19, "配方代号去重保留第一条"),
            new Goal(0, "窑炉耗电量的平均值", "ambiguous"),
            new Goal(0, "读取 kilns.csv", "prerequisite"),
            new Goal(0, "釉层厚度的最大值", "printedOnly"),
            new Goal(0, "按器形求重量最小值", "missingGrouping"),
            new Goal(0, "器物编号去重保留第一条", "wrongField"),
            new Goal(0, "按窑号求合格件数的总和", "wrongField"),
            new Goal(0, "把搁板位置按两列左连接到作品记录", "wrongJoin"),
            new Goal(0, "求窑炉能耗的三次移动平均", "window"),
            new Goal(0, "先标记重复编号再去重保留最后一条", "composite"),
            new Goal(0, "素烧与釉烧的区别是什么", "absent"));

    @Test void reportOperationCoverageBeforeRanking() {
        int labeled = 0, correct = 0, wrong = 0, spurious = 0;
        for (var cell : BOOK) {
            var ranked = new Ranked(cell.passage(), "", true);
            var actual = EvidenceSelection.inspect(List.of(ranked)).get(0).example().operation();
            if (cell.operation() == null) {
                if (actual != null) spurious++;
            } else {
                labeled++;
                if (actual == cell.operation()) correct++;
                else if (actual != null) wrong++;
            }
            if (actual != cell.operation()) {
                System.out.printf("POTTERY operation cell=%d expected=%s actual=%s%n",
                        cell.id(), cell.operation(), actual);
            }
        }
        System.out.printf("POTTERY operations=%d correct=%d wrong=%d missed=%d controls=%d spurious=%d%n",
                labeled, correct, wrong, labeled - correct - wrong, BOOK.size() - labeled, spurious);
        assertThat(BOOK).extracting(Cell::id).doesNotHaveDuplicates();
        assertThat(labeled).isEqualTo(17);
    }

    @Test void reportRetrievalAndPreselectionWithoutDiscardingErrors() {
        var pool = BOOK.stream().map(Cell::passage).toList();
        int positives = 0, first = 0, top3 = 0, recalled = 0, lexical = 0;
        int right = 0, wrong = 0, unsupported = 0;
        for (int i = 0; i < GOLD.size(); i++) {
            var goal = GOLD.get(i);
            var ranked = EvidenceRanker.rank(pool, goal.request());
            var cells = ranked.stream().map(r -> r.passage().fragmentNumber()).toList();
            int rank = cells.indexOf(goal.cell());
            var choice = EvidenceSelection.choose(EvidenceSelection.inspect(ranked), goal.request(), false, pool);
            int selected = choice.index() < 0 ? 0 : cells.get(choice.index());
            boolean match = rank >= 0 && ranked.get(rank).lexicalMatch();
            if (goal.cell() > 0) {
                assertThat(pool).anyMatch(p -> p.direct() && p.fragmentNumber() == goal.cell());
                positives++;
                if (rank == 0) first++;
                if (rank >= 0 && rank < 3) top3++;
                if (rank >= 0) recalled++;
                if (match) lexical++;
                if (selected == goal.cell()) right++;
                else if (selected != 0) wrong++;
            } else if (selected != 0) unsupported++;
            if (selected != 0) assertThat(ranked.get(choice.index()).passage().direct()).isTrue();
            System.out.printf("POTTERY id=%d reason=%s expected=%d rank=%d lexical=%b selected=%d note=%s%n",
                    i + 1, goal.reason(), goal.cell(), rank + 1, match, selected, choice.note());
        }
        int negatives = GOLD.size() - positives;
        System.out.printf("POTTERY positive=%d first=%d top3=%d recalled=%d lexical=%d right=%d wrong=%d abstained=%d negative=%d rejected=%d unsupported=%d%n",
                positives, first, top3, recalled, lexical, right, wrong, positives - right - wrong,
                negatives, negatives - unsupported, unsupported);
        assertThat(positives).isEqualTo(15);
        assertThat(negatives).isEqualTo(10);
        assertThat(GOLD).extracting(Goal::request).doesNotHaveDuplicates();
    }
}
