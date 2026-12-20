package com.smartcourse.backend.teaching.grounding;

import com.smartcourse.backend.teaching.grounding.EvidenceRanker.Passage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class EvidenceSelectionTest {
    private Passage sample(long id, String code) {
        return new Passage(id, 1, 0, "图书借阅.ipynb", 7, "馆藏统计", code, "第3格", null, true);
    }

    private Optional<String> choice(String goal, Passage... pool) {
        var ranked = EvidenceRanker.rank(List.of(pool), goal);
        int i = EvidenceSelection.choose(EvidenceSelection.inspect(ranked), goal, false, List.of(pool)).index();
        return i < 0 ? Optional.empty() : Optional.of(ranked.get(i).passage().quote());
    }

    @Test void aRecognizedOperationDoesNotOverrideConflictingFieldsOrGraphTopics() {
        var copy = new Passage(1,1,0,"目录",1,"馆藏条码检查",
                "books.duplicated('copy_id')", "第2页", null,true);
        var reader = new Passage(2,1,0,"目录",2,"读者编号清理",
                "loans.drop_duplicates('reader_id', keep='first')", "第6页", null,true);
        assertThat(choice("馆藏条码去重保留第一条", copy, reader)).isEmpty();
        assertThat(choice("读者编号去重保留第一条", copy, reader)).contains(reader.quote());
        assertThat(choice("按 `copy_id` 去重保留第一条", reader)).isEmpty();
        assertThat(choice("按 'id' 去重保留第一条", reader)).isEmpty();
        assertThat(choice("按 'reader_id' 去重保留第一条", reader)).contains(reader.quote());
        assertThat(choice("按 'Reader_ID' 去重保留第一条", reader)).isEmpty();
        assertThat(choice("检查缺失值", sample(4,"books.title.isna()"))).isPresent();
    }

    @Test void exactAggregateLiteralsAreDistinctFromListsFunctionsAndQuotedExamples() {
        var p = sample(1, "books.groupby('floor').days.agg('mean')");
        assertThat(choice("分组求平均借阅时长", p)).contains(p.quote());
        var min = sample(2, "books.days.aggregate(func=\"min\")");
        assertThat(choice("求最小值", min)).contains(min.quote());
        assertThat(choice("按分馆分组求最小值", min)).isEmpty();
        for (var s : List.of("books.agg(['mean','min'])","books.agg(mean)", "books.agg('mean',axis=1)",
                "books.agg('mean' + postfix)", "print(\"books.agg('mean')\")", "books.rolling(2).agg('mean')"))
            assertThat(choice("求平均",sample(9,s))).as(s).isEmpty();
    }

    @Test void orderAndResourceIdsDoNotChooseTheOperation() {
        String median = "books.groupby('branch').days.median()";
        String sum = "books.groupby('branch').days.sum()";
        for (boolean reverse : List.of(true, false)) {
            var a = sample(reverse ? 5 : 2, sum);
            var b = sample(reverse ? 2 : 5, median);
            assertThat(choice("分组求借阅时长中位数", a, b)).contains(median);
            assertThat(choice("分组求借阅时长中位数", b, a)).contains(median);
            assertThat(choice("求和", a, b)).contains(sum);
            assertThat(choice("分组求借阅时长中位数", a)).isEmpty();
            assertThat(choice("分组求借阅时长中位数", sample(8,"books.days.median()"))).isEmpty();
            assertThat(choice("分组求借阅时长中位数", b, sample(8, median.replace("branch","author")))).isEmpty();
            var partial = EvidenceSelection.inspect(EvidenceRanker.rank(List.of(a,b), "求和"));
            assertThat(EvidenceSelection.choose(partial, "求和", true, List.of(a, b)).index())
                    .isNegative();
        }
    }

    @Test void abstainsForNegationMultipleOperationsQuotedCodeAndUnsupportedArguments() {
        var sum = sample(3, "books.groupby('branch').days.sum()");
        for (String goal : List.of("按馆分组", "分组求和与平均", "不要分组求和", "比较分组求和的方法"))
            assertThat(choice(goal, sum)).as(goal).isEmpty();
        for (String code : List.of("print('books.sum()')", "# books.sum()", "books.mean() # books.sum()",
                "books.sum() + books.mean()", "books.summary()"))
            assertThat(choice("sum", sample(5, code))).as(code).isEmpty();
        for (String code : List.of("books.fillna(0.5)", "books.fillna('0')", "books.fillna(value)"))
            assertThat(choice("用零填充空值", sample(5, code))).as(code).isEmpty();
        var first = sample(9, "books.drop_duplicates('id', keep='first')");
        assertThat(choice("去重保留第一条", first)).contains(first.quote());
        assertThat(choice("去重保留末条", first)).isEmpty();
        assertThat(choice("去重保留第一条", sample(9, "books.drop_duplicates('id', keep=choice)"))).isEmpty();
    }

    @Test void checksLiteralColumnsInsteadOfAssumingEveryMergeUsesTwoKeys() {
        String goal = "多键连接";
        var two = sample(1, "books.merge(log, on=['branch','id'])");
        var one = sample(2, "books.merge(log, on=['branch,id'])");
        assertThat(choice(goal, one)).isEmpty();
        assertThat(choice(goal, sample(3, "books.merge(log, on=keys)"))).isEmpty();
        assertThat(choice(goal, two, one)).contains(two.quote());
    }

    @Test void explicitKeyCountIsPartOfTheRequestedOperation() {
        var three = sample(3, "log.merge(books, on=['branch','day','id'])");
        var two = sample(2, "log.merge(books, on=['branch','id'])");
        assertThat(choice("多键连接", three)).contains(three.quote());
        for (String goal : List.of("双键连接", "用两列合并")) {
            assertThat(choice(goal, three)).as(goal).isEmpty();
            assertThat(choice(goal, three, two)).as(goal).contains(two.quote());
        }
        assertThat(choice("双键左连接", two)).isEmpty();
        assertThat(choice("双键连接", sample(1, "log.merge(books, on=['id','id'])"))).isEmpty();
    }

    @Test void simpleAggregatesCannotJustifyModifiedStatistics() {
        var mean = sample(7, "books.groupby('branch').days.mean()");
        assertThat(choice("平均借阅时长", mean)).contains(mean.quote());
        for (var goal : List.of("求加权平均借阅时长", "分组后计算滚动平均", "求移动平均值"))
            assertThat(choice(goal, mean)).as(goal).isEmpty();
        assertThat(choice("分组求和", sample(8, "books.days.sum()"))).isEmpty();
        assertThat(choice("按馆求和", sample(8, "books.days.sum()"))).isEmpty();
    }

    @Test void refusesNegatedAndUnfinishedExamplesEvenWhenNamesMatch() {
        var sum = sample(8, "books.groupby('branch').sum()");
        for (String goal : List.of("不分组求和", "别求和", "不求和", "排除求和", "不需要分组求和"))
            assertThat(choice(goal, sum)).as(goal).isEmpty();
        for (String code : List.of("books.sum(", "books.sum( # 这里没有结束", "books.sum(axis=1"))
            assertThat(choice("sum()", sample(7, code))).as(code).isEmpty();
        var mark = sample(5, "df.duplicated('branch', keep=False)");
        assertThat(choice("duplicated(keep=False)", mark)).contains(mark.quote());
        assertThat(choice("duplicated(keep=False)", sample(6, "df.duplicated('branch')"))).isEmpty();
    }
}
