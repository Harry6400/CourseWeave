package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Fragment;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Hit;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PythonEvidenceRankerTest {
    private static KnowledgeNode node(String name) {
        var n = new KnowledgeNode();
        n.setNodeName(name);
        n.setStatus("CONFIRMED");
        return n;
    }

    private static List<Fragment> parts(String... lines) {
        return IntStream.range(0, lines.length)
                .mapToObj(i -> new Fragment(i + 1, "第" + (i + 1) + "页", null, lines[i])).toList();
    }

    @Test
    void examplesOutrankRepeatedHeadingsAndAmbiguousCallsWithoutMovingTheirEvidence() {
        var lines = parts("目录：多键连接 ...... 2", "多键连接", "多键连接", "a.merge(b)",
                "a.merge(b, on='x')", "a.merge(b, on=['x'])", "多键合并之前检查空键。",
                "df.merge (other, on = ['a', 'b'])", "df.merge  (other, on = ['a', 'b'])");
        var nodes = List.of(node("多键连接"));
        var hits = MaterialEvidence.match(lines,nodes);
        assertThat(hits).extracting(Hit::number).containsExactly(8,7,4,2);
        assertThat(hits).isEqualTo(MaterialEvidence.match(lines, nodes));
        assertThat(hits.get(0).location()).isEqualTo("第8页");
        assertThat(hits.get(0).quote()).isEqualTo(lines.get(7).text());
        assertThat(hits.get(2).term()).isEqualTo("merge(");
    }

    @Test
    void longMergeQuotePreservesBothColumnsAndTheOriginalTerm() {
        String code = "rows.merge(filtered_daily_departures, how='inner', on=['route_id', 'service_day'])";
        assertThat(MaterialEvidence.match(parts(code), List.of(node("多键连接"))))
                .singleElement().satisfies(hit -> {
                    assertThat(hit.term()).isEqualTo("merge(");
                    assertThat(hit.quote()).isEqualTo(code);
                    assertThat(hit.context()).contains(hit.quote());
                });
    }

    @Test
    void pythonIdentifierBoundariesAndSyntaxDisallowUnrelatedAliases() {
        var pending = node("loop");
        pending.setStatus("DRAFT");
        var nodes = List.of(node("文件读取"), node("内连接"), node("循环结构"), node("函数定义"),
                node("多键连接"), node("异常处理"), node("map"), pending);
        var irrelevant = parts("reopen(path)", "before the loop: for all readers", "somedata.merge_shadow()",
                "entry: 23", "bitmap", "my_merge(x)", "def only", "somehow='inner'");
        assertThat(MaterialEvidence.match(irrelevant, nodes)).isEmpty();
        var code = parts("table = pd.read_excel (path)", "a.merge(b, how = 'inner', on='x')",
                "for n in range(3):", "def f(x):", "except ValueError as e:", "结果用 map 展示");
        assertThat(MaterialEvidence.match(code,nodes)).extracting(Hit::number).containsExactly(1,2,3,4,5,6);
    }

    @Test
    void returnsOneHitPerNodePerPageAndKeepsUnicodeAndZeroTimestamp() {
        // 22 Han characters + "pd." put the 26-char excerpt boundary on the emoji's low surrogate.
        var line = "İ🙂" + "甲".repeat(22) + "pd.DataFrame({'a':[1]}) 这里演示数据框";
        var parts = List.of(new Fragment(1,"00:00:00",0,line));
        var hits = MaterialEvidence.match(parts, List.of(node("数据框")));
        assertThat(hits).singleElement().satisfies(h -> {
            assertThat(h.second()).isZero();
            assertThat(h.term()).isEqualTo("DataFrame(");
            assertThat(h.quote()).startsWith("🙂").contains(h.term());
            assertThat(line).contains(h.quote(),h.context());
        });
    }

    @Test
    void aLectureUsesTheShortTermForAConfirmedLongerGraphLabel() {
        var spoken = MaterialEvidence.captions("1\n00:00:02,140 --> 00:00:03,500\n我们使用左连接，\n\n"
                + "2\n00:00:04,840 --> 00:00:07,500\n左连接保留左表的全部记录，\n\n"
                + "3\n00:00:11,780 --> 00:00:14,220\n请用左连接完成这个练习。");
        var hits=MaterialEvidence.match(spoken,List.of(node("左连接保留未匹配左表记录"),node("内连接"),
                node("左连接与内连接的比较")));
        assertThat(hits).extracting(Hit::second).containsExactlyInAnyOrder(2,4,11);
        assertThat(hits).allSatisfy(hit->{
            assertThat(hit.name()).isEqualTo("左连接保留未匹配左表记录");
            assertThat(hit.term()).isEqualTo("左连接");
            assertThat(hit.quote()).contains("左连接");
        });
    }

    @Test
    void joinModesDoNotAliasOneAnotherOrReportSimilarIdentifiers() {
        var hits=MaterialEvidence.match(parts("data.merge(b,how='left')","how = \"inner\"",
                "somehow='left'","how='left_only'","left joining","LEFT JOIN table_b"),
                List.of(node("左连接"),node("内连接保留双方匹配")));
        assertThat(hits).extracting(Hit::number).containsExactly(1,6,2);
        assertThat(hits).extracting(Hit::term).containsExactly("how='left'","LEFT JOIN","how = \"inner\"");
    }

    @Test
    void codeWinsEvenWhenLaterThanTheFourthDistinctHit() {
        var hits = MaterialEvidence.match(parts("缺失值一", "缺失值二", "缺失值三", "缺失值四",
                "请验证缺失值的处理", "df.fillna(0)", "df.isna()", "df.dropna()"), List.of(node("缺失值")));
        assertThat(hits).extracting(Hit::number).containsExactly(6,7,8,5);
    }

    @Test
    void doesNotRecommendASingleColumnWithACommaOrAKeyFromAnInnerOperation() {
        var lines = parts("df.merge(right, on=['city,date'])", "df.merge(other.dropna(), on=['city','date'])",
                "df.merge(other.match(on=['a','b']), on='day')");
        assertThat(MaterialEvidence.match(lines, List.of(node("多键连接"))))
                .extracting(Hit::number).containsExactly(2);
    }
}
