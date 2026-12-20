package com.smartcourse.backend.teaching.extraction;

import java.util.List;
import org.junit.jupiter.api.Test;
import static com.smartcourse.backend.teaching.extraction.PythonOperation.*;
import static org.assertj.core.api.Assertions.assertThat;

class PythonOperationTest {
    @Test void distinguishesClassroomOperationsWithoutRunningTheCell() {
        var calls = List.of("sum()", "mean()", "max()", "min()", "median()", "isnull()", "dropna()",
                "fillna(value=0.0)", "ffill()", "bfill()", "duplicated()", "drop_duplicates(keep='first')",
                "drop_duplicates('key', keep=\"last\")", "merge(other, on=['key','day'])");
        assertThat(calls.stream().map(call -> read("table." + call).operation()).toList())
                .containsExactly(SUM, MEAN, MAX, MIN, MEDIAN, IS_MISSING, DROP_MISSING, FILL_ZERO, FORWARD,
                        BACKWARD, MARK_DUPLICATES, KEEP_FIRST, KEEP_LAST, MULTIPLE_KEYS);
        assertThat(read("x.groupby('a')['b'].sum() # y.mean()").grouped()).isTrue();
        assertThat(read("x['.groupby(2)'].sum()").grouped()).isFalse();
        assertThat(read("x.duplicated(keep=False)").markAll()).isTrue();
        assertThat(read("x.duplicated('keep=False')").markAll()).isFalse();
    }

    @Test void incompleteOrIndirectExamplesHaveNoOperation() {
        for (var quote : List.of("x.merge(y, on=['a,b'])", "x.drop_duplicates(keep=False)",
                "x.drop_duplicates(keep=config)", "x.fillna(value='0')", "x.sum( # )",
                "x.sum()\nx.mean()", "'x.sum()'", "x.mean(); x", "a".repeat(512) + ".min()")) {
            assertThat(read(quote).operation()).as(quote).isNull();
        }
    }

    @Test void readsOnlyTheCallInsideTheQuoteAndItsAdjacentKeyDeclaration() {
        String call = "paired = a.merge(b, on=fields, validate='one_to_many')";
        String definition = "fields = ['site', 'day']\n";
        String quote = "day']\npaired = a.merge(b, on=fields, validate=";
        String context = definition + call + "\nother = b.drop_duplicates(";
        assertThat(read(quote, context).operation()).isEqualTo(MULTIPLE_KEYS);
        assertThat(read(quote, context).adjacentDefinition()).isTrue();
        assertThat(read("b.drop_duplicates(", context).operation()).isNull();
        for (String prefix : List.of("", "fields = ['day']\n", "fields = get_keys()\n", "names = ['a','b']\n",
                definition + "fields.pop()\n", definition + "fields = ['day']\n", "if ok:\n    " + definition,
                "fields = ['site,day']\n", "fields = ['a', 'b']; fields = []\n", definition + "# "))
            assertThat(read(call, prefix + call).operation()).as(prefix).isNull();
        assertThat(read(call, definition + call + "\n" + call).operation()).isNull();
    }

    @Test void distinctKeysRequireACompleteUnambiguousMapping() {
        String quote = "logs.merge(dim, on=cols)";
        for (String value : List.of("['site', 'site']", "['site', \"site\"]", "[1, 1]")) {
            assertThat(read(quote, "cols = " + value + "\n" + quote).operation()).as(value).isNull();
            assertThat(read("logs.merge(dim, on=" + value + ")").operation()).as(value).isNull();
        }
        for (String args : List.of("left_on=['a','b']", "left_on=['a','b'], right_on=['c']",
                "on=['a','b'], right_on=['c','d']", "on=['a','b'], on=['a','c']"))
            assertThat(read("logs.merge(dim, " + args + ")").operation()).as(args).isNull();
        for (String args : List.of("left_on=['a','b'], right_on=['c','d']", "on=['a,b','c']",
                "on=['a','b'], how='left'", "on=[0, 1]", "on=['线路', '日期']"))
            assertThat(read("logs.merge(dim, " + args + ")").operation()).as(args).isEqualTo(MULTIPLE_KEYS);
    }

    @Test void incompleteWindowCannotTurnACommentOrStringIntoAnOperation() {
        String quote = "df.mean()";
        assertThat(read(quote, "x = df.mean() # df.sum()").operation()).isEqualTo(MEAN);
        for (String context : List.of("print('df.mean()')", "# df.mean()", "df.max()", "df.max() # df.mean()",
                "text = \"\"\"\ndf.mean()\n\"\"\""))
            assertThat(read(quote, context).operation()).as(context).isNull();
    }
}
