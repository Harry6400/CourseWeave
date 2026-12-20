package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Ranked;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Fixed after the weather and library examples. Only the listed cell is sufficient for each goal.
 * A zero label requires manual review (unavailable, indirect, or multiple valid sources). */
class MeetNotebookHoldoutTest {
    private record Goal(String request, int cell) {}
    private static Passage row(int cell, int node, String topic, String code) {
        return new Passage(81, 3, 0, "校运会.ipynb", node, topic, code,
                "第" + cell + "个单元格", null, node != 1, cell, code);
    }

    private static final List<Passage> DATA = List.of(
            row(1, 1, "读取成绩", "runs = pd.read_csv('finals.csv')"),
            row(2, 2, "成绩缺测", "runs.seconds.isna()"),
            row(3, 2, "成绩缺测", "runs = runs.dropna(subset=['seconds'])"),
            row(4, 3, "参赛名单", "entrants.duplicated('bib', keep=False)"),
            row(5, 3, "参赛名单", "entrants.drop_duplicates('bib', keep='first')"),
            row(6, 4, "统计成绩", "runs.groupby('event').seconds.min()"),
            row(7, 4, "统计成绩", "runs.groupby('event').seconds.median()"),
            row(8, 4, "统计成绩", "runs.groupby('event').seconds.mean()"),
            row(9, 4, "统计成绩", "runs.groupby('team').points.sum()"),
            row(10, 5, "成绩关联", "runs.merge(entrants, on=['event', 'bib'])"),
            row(11, 5, "成绩关联", "runs.merge(lanes, on=['event', 'bib', 'round'])"),
            row(12, 2, "成绩缺测", "runs.points.fillna(0)"),
            row(13, 2, "成绩缺测", "runs.points.fillna(0)"),
            row(14, 4, "统计成绩", "print('runs.seconds.max()')"));
    private static final List<Goal> GOLD = List.of(
            new Goal("检测空值，核对计时是否缺失", 2),
            new Goal("剔除计时缺测的成绩行", 3),
            new Goal("标记全部重复的参赛号码", 4),
            new Goal("相同号码去重保留第一条", 5),
            new Goal("各项目分组求用时最小值", 6),
            new Goal("分别统计各项目的最快完赛时间", 6),
            new Goal("按竞赛项目计算中位数", 7),
            new Goal("按项目分组计算平均用时", 8),
            new Goal("分组求和得到团队总分", 9),
            new Goal("用两列合并成绩与参赛名单", 10),
            new Goal("按项目、号码和轮次三列合并赛道", 11),
            new Goal("补零处理缺失积分", 0),
            new Goal("求最大值", 0),
            new Goal("成绩去重保留最后一条", 0),
            new Goal("读取 finals.csv", 0),
            new Goal("比赛场地的海拔是多少", 0),
            new Goal("按积分加权平均用时", 0),
            new Goal("比较中位数与最小值", 0),
            new Goal("求前四名成绩的标准差", 0));

    @Test void reportRanksAndPreselectionSeparately() {
        int positives = 0, first = 0, top3 = 0, baselineRight = 0, baselineWrong = 0, baselineUnsupported = 0;
        int right = 0, wrong = 0, unsupported = 0;
        for (int i = 0; i < GOLD.size(); i++) {
            var goal = GOLD.get(i);
            var ranked = EvidenceRanker.rank(DATA, goal.request());
            var cells = ranked.stream().map(r -> r.passage().fragmentNumber()).toList();
            int index = cells.indexOf(goal.cell());
            int baseline = ranked.stream().filter(Ranked::lexicalMatch).map(Ranked::passage)
                    .filter(Passage::direct).mapToInt(Passage::fragmentNumber).findFirst().orElse(0);
            int selected = EvidenceSelection.choose(EvidenceSelection.inspect(ranked), goal.request(), false, DATA).index();
            int cell = selected < 0 ? 0 : cells.get(selected);
            if (goal.cell() > 0) {
                positives++;
                if (index == 0) first++;
                if (index >= 0 && index < 3) top3++;
                if (baseline == goal.cell()) baselineRight++;
                else if (baseline != 0) baselineWrong++;
                if (cell == goal.cell()) right++;
                else if (cell != 0) wrong++;
            } else {
                if (baseline != 0) baselineUnsupported++;
                if (cell != 0) unsupported++;
            }
            System.out.printf("MEET id=%d expected=%d rank=%d baseline=%d selected=%d%n",
                    i + 1, goal.cell(), index + 1, baseline, cell);
        }
        System.out.printf("MEET positives=%d first=%d top3=%d negatives=%d oldRight=%d oldWrong=%d oldUnsupported=%d right=%d wrong=%d unsupported=%d%n",
                positives, first, top3, GOLD.size() - positives, baselineRight, baselineWrong, baselineUnsupported, right, wrong, unsupported);
        assertThat(right).as("must retain useful suggestions").isGreaterThanOrEqualTo(positives / 2);
        assertThat(wrong).as("incorrect operation").isZero();
        assertThat(unsupported).as("manual review required").isZero();
    }
}
