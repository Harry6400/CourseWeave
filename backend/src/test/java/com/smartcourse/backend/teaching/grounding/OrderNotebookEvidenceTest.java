package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Ranked;
import com.smartcourse.backend.teaching.service.MaterialEvidence;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Hit;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Synthetic source only. Ranking assumes a teacher accepted the matched examples for four targets. */
class OrderNotebookEvidenceTest {
    private static final String FILE = "门店订单与营业日.ipynb";
    private static final String NOTEBOOK = """
            {"nbformat":4,"cells":[
              {"cell_type":"markdown","source":"同一家门店跨日营业。只比店号会把不同日期的订单配在一起。"},
              {"cell_type":"raw","source":"raw.merge(calendar, on=['store_id','day'])"},
              {"cell_type":"code","source":"orders.merge(calendar, on='store_id')"},
              {"cell_type":"code","source":"orders.merge_backup(calendar, on=['store_id','day'])"},
              {"cell_type":"code","source":"orders['amount'].isna()"},
              {"cell_type":"code","source":"orders.dropna(subset=['store_id','day'])"},
              {"cell_type":"code","source":"orders['amount'].fillna(0)"},
              {"cell_type":"code","source":"orders.duplicated('order_id', keep=False)"},
              {"cell_type":"code","source":"orders.drop_duplicates('order_id', keep='last')"},
              {"cell_type":"code","source":["orders.merge(calendar, ","on=['store_id','day'])"]},
              {"cell_type":"code","source":"orders.groupby('store_id').amount.sum()"},
              {"cell_type":"code","source":"orders.groupby('store_id').amount.mean()"},
              {"cell_type":"code","source":"orders.merge(calendar, on=['store_id','day'])"},
              {"cell_type":"code","source":"print('收银小票')","outputs":[{"text":"orders.fillna(999)"}]}
            ]}
            """;

    private static KnowledgeNode target(long id, String name) {
        var node = new KnowledgeNode();
        node.setId(id);
        node.setNodeName(name);
        node.setStatus("CONFIRMED");
        return node;
    }

    private final List<MaterialEvidence.Fragment> cells =
            MaterialEvidence.parse(FILE, NOTEBOOK.getBytes(StandardCharsets.UTF_8));
    private final List<Hit> hits = MaterialEvidence.match(cells, List.of(
            target(1, "多键连接"), target(2, "缺失值"), target(3, "数据去重"), target(4, "分组聚合")));

    @Test
    void suggestionsKeepPhysicalCellsAndRecheckingDetectsBothCopies() {
        assertThat(hits).extracting(Hit::number).containsExactlyInAnyOrder(5, 6, 7, 8, 9, 10, 11, 12);
        for (var hit : hits) {
            assertThat(hit.location()).isEqualTo("第" + hit.number() + "个单元格");
            assertThat(cells).filteredOn(cell -> cell.number() == hit.number()).singleElement()
                    .satisfies(cell -> assertThat(hit.quote()).isEqualTo(cell.text()));
        }
        var join = hits.stream().filter(hit -> hit.name().equals("多键连接")).findFirst().orElseThrow();
        assertThat(join.number()).isEqualTo(10);
        var check = MaterialEvidence.compare(join, cells);
        assertThat(check.state()).isEqualTo("多处匹配");
        assertThat(check.candidates()).extracting(MaterialEvidence.Fragment::number).containsExactly(10, 13);
    }

    private record Goal(String text, int cell) {}

    // One worked example per operation, plus two less explicit teacher questions to expose vocabulary gaps.
    private static final List<Goal> OPERATIONS = List.of(
            new Goal("用门店和日期两列合并订单与营业日表", 10),
            new Goal("检测空值", 5),
            new Goal("删除门店或日期缺失的订单", 6),
            new Goal("用零填充空值", 7),
            new Goal("标记重复订单号", 8),
            new Goal("订单号去重保留末条", 9),
            new Goal("按门店分组合计订单金额", 11),
            new Goal("按门店分组求平均金额", 12));
    private static final List<Goal> PARAPHRASES = List.of(
            new Goal("按门店分组计算客单价", 12),
            new Goal("找出哪些订单号出现过多次", 8));

    private List<Passage> passages() {
        return hits.stream().map(hit -> new Passage(1, 1, 0, FILE, hit.nodeId(), hit.name(),
                hit.quote(), hit.location(), hit.second(), true)).toList();
    }

    private int rankOf(Goal goal, List<Passage> pool) {
        var source = cells.stream().filter(cell -> cell.number() == goal.cell()).findFirst().orElseThrow();
        var ranking = EvidenceRanker.rank(pool, goal.text());
        // Count graph-only fallbacks toward position, never as hits.
        for (int i = 0; i < ranking.size(); i++) {
            var item = ranking.get(i);
            if (item.lexicalMatch() && item.passage().location().equals(source.location())
                    && item.passage().quote().equals(source.text())) return i + 1;
        }
        return 0;
    }

    @Test
    void rankCompetingOperationsAtTheirOriginalLocations() {
        var pool = passages();
        var goals = Stream.concat(OPERATIONS.stream(), PARAPHRASES.stream()).toList();
        int first = 0, topThree = 0;
        for (var goal : goals) {
            int rank = rankOf(goal, pool);
            if (rank == 1) first++;
            if (rank >= 1 && rank <= 3) topThree++;
            if (rank != 1) System.out.printf("ORDER_EVIDENCE goal=%s expectedCell=%d rank=%s%n",
                    goal.text(), goal.cell(), rank == 0 ? "miss" : rank);
            // Require the explicit operations. Report paraphrases without freezing known misses.
            if (OPERATIONS.contains(goal)) assertThat(rank).as(goal.text()).isEqualTo(1);
        }
        System.out.printf("ORDER_EVIDENCE queries=%d first=%d topThree=%d%n", goals.size(), first, topThree);
    }

    @Test
    void unrelatedGoalsReceiveOnlyGraphFallbacks() {
        var pool = passages();
        for (var goal : List.of("快递运费怎么计算", "员工排班规则是什么", "如何申请电子发票")) {
            assertThat(EvidenceRanker.rank(pool, goal)).as(goal).isNotEmpty().noneMatch(Ranked::lexicalMatch);
        }
    }
}
