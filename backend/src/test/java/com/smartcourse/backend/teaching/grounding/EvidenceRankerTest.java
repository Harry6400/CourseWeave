package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class EvidenceRankerTest {
    static Passage item(long id, long topic, String quote, boolean direct) {
        return new Passage(id, 1, 0, "资料" + id, topic, "知识点" + topic, quote, "第1页", null, direct);
    }

    @Test
    void codeIdentifiersAreWholeTermsAndAliasesConnectChineseToPython() {
        var hits = List.of(item(9, 1, "out = df.dropna_backup()", true),
                item(6, 1, "out = df.dropna()", true), item(5, 1, "out = df.shape", true));
        assertThat(EvidenceRanker.rank(hits, "缺失值处理").get(0).passage().resourceId()).isEqualTo(6L);
        assertThat(EvidenceRanker.rank(hits, "ＤＲＯＰＮＡ").get(0).reason()).contains("dropna");
        assertThat(EvidenceRanker.rank(hits, "").get(0).passage().resourceId()).isEqualTo(9L);
    }

    @Test
    void graphOnlyMatchDoesNotClaimItAnswersTheGoal() {
        var example = List.of(item(5, 1, "frame.shape", true));
        assertThat(EvidenceRanker.rank(example, "一对多连接").get(0).reason()).contains("仅图谱关联");
        assertThat(EvidenceRanker.rank(example, "").get(0).reason()).doesNotContain("未命中");
    }

    @Test
    void explicitCodeKeepsItsMeaningAndCompositeKeysBeatGenericMerges() {
        var items = List.of(item(7, 2, "x.merge(y, on='id')", true),
                item(4, 2, "x.merge(y, on=['day', 'id'])", true));
        assertThat(EvidenceRanker.rank(items, "双键连接").get(0).passage().resourceId()).isEqualTo(4);
        var missing = List.of(item(9, 2, "data.dropna()", true), item(1, 2, "data.fillna(0)", true));
        assertThat(EvidenceRanker.rank(missing, "fillna").get(0).passage().resourceId()).isEqualTo(1);
    }

    @Test
    void verbsDistinguishNeighboringOperationsButDoNotImplyAnObjectOnTheirOwn() {
        var examples = List.of(item(9, 1, "x.isna()", true), item(3, 1, "x.dropna()", true),
                item(4, 1, "x.fillna(median)", true), item(5, 1, "x.drop_duplicates()", true));
        assertThat(EvidenceRanker.rank(examples, "移除含缺失值的行").get(0).passage().resourceId()).isEqualTo(3);
        assertThat(EvidenceRanker.rank(examples, "缺失值填充").get(0).passage().resourceId()).isEqualTo(4);
        assertThat(EvidenceRanker.rank(examples, "删除目录").get(0).lexicalMatch()).isFalse();
        assertThat(EvidenceRanker.rank(examples, "剔除重复值").get(0).passage().resourceId()).isEqualTo(5);
    }

    @Test
    void coversTargetsBeforePrerequisitesOrDuplicateSources() {
        var hits = List.of(item(2, 1, "多键连接", true), item(3, 1, "多键连接", true),
                item(4, 1, "连接方法", true), item(5, 2, "去重", true), item(6, 3, "多键连接", false));
        assertThat(EvidenceRanker.rank(hits, "多键连接")).extracting(r -> r.passage().resourceId())
                .containsExactly(3L, 5L, 6L, 4L);
        assertThat(EvidenceRanker.rank(LongStream.range(1, 101)
                .mapToObj(i -> item(i, i, "知识点 " + i, true)).toList(), "知识点")).hasSize(12);
    }
}
