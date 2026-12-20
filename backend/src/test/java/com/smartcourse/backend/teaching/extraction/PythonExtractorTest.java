package com.smartcourse.backend.teaching.extraction;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft.Node;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class PythonExtractorTest {
    private static PythonExtractor.Extraction run(String script) throws IOException {
        return PythonExtractor.extract(SourceBlocks.script(script.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void classroomNotebookExposesTheTwoMergeRulesWithCellReferences() throws IOException {
        var path = Path.of("src/main/java/com/smartcourse/backend/teaching/demo/validation.ipynb");
        var result = PythonExtractor.extract(SourceBlocks.notebook(Files.readAllBytes(path)));
        assertThat(result.draft().nodes()).extracting(Node::name)
                .contains("文件读取", "多键连接", "表连接", "数据去重", "结果校验");
        assertThat(result.draft().nodes()).filteredOn(n -> n.name().equals("多键连接"))
                .singleElement().satisfies(n -> {
                    assertThat(n.location()).contains("第4个单元格");
                    assertThat(n.quote()).contains("on=keys");
                });
    }

    @Test
    void respectsPhysicalCellPositionsAndExcludesOutputsMetadataAndRawCells() throws IOException {
        String notebook = """
                {"nbformat":4,"metadata":{"title":"class Test:"},"cells":[
                  {"cell_type":"markdown","source":["# 文件读取"]},
                  {"cell_type":"raw","source":"数据去重"},
                  {"cell_type":"code","source":["a = pd.read_csv(", "\\"input.csv\\")"],
                    "outputs":[{"text":"df.drop_duplicates()"}]},
                  {"cell_type":"code","source":"b = a.dropna()"}
                ]}
                """;
        var result = PythonExtractor.extract(SourceBlocks.notebook(notebook.getBytes(StandardCharsets.UTF_8)));
        assertThat(result.draft().nodes()).extracting(Node::name).containsExactly("文件读取", "缺失值");
        assertThat(result.draft().nodes().get(0).quote()).isEqualTo("a = pd.read_csv(\"input.csv\")");
        assertThat(result.draft().nodes().get(0).location()).contains("第3个单元格");
        assertThat(result.review().matches().get(0).occurrences()).isEqualTo(2);
        assertThat(result.review().links()).anySatisfy(link -> {
            assertThat(link.kind()).isEqualTo("FLOW");
            assertThat(link.reason()).contains("第3个单元格", "第4个单元格", "定义 a");
        });
    }

    @Test
    void followsOnlyVisibleAssignmentsAndIgnoresQuotedCodeAndComments() throws IOException {
        var result = run("""
                # df.dropna()
                a = pd.read_excel('data.csv')
                note = '''df.groupby('x')
                b = a.fillna(0)'''
                a = other
                b = a.drop_duplicates()
                """);
        assertThat(result.draft().nodes()).extracting(Node::name).containsExactly("文件读取", "数据去重");
        assertThat(result.review().links()).isEmpty();
    }

    @Test
    void separatesCompositeListsFromColumnNamesContainingCommas() throws IOException {
        var result = run("""
                table = pd.DataFrame()
                a = table.merge(other, on=['line,day'])
                b = table.merge(
                    other, on=['line', 'day'])
                assert len(b) > 0
                """);
        assertThat(result.draft().nodes()).extracting(Node::name)
                .containsExactly("数据框", "表连接", "多键连接", "结果校验");
        assertThat(result.draft().nodes().get(2).location()).contains("第3–4行");
        assertThat(result.draft().nodes().get(2).quote()).contains("['line', 'day']");
        assertThat(result.review().links()).hasSameSizeAs(result.draft().edges());
    }

    @Test
    void rejectsOutputOnlyUnrecognizedAndMalformedMaterials() {
        assertThatThrownBy(() -> run("# a.dropna()\nprint('pd.DataFrame()')")).hasMessageContaining("没有识别");
        assertThatThrownBy(() -> run("df = pd.read_csv('password.txt')")).hasMessageContaining("隐私");
        assertThatThrownBy(() -> SourceBlocks.notebook(
                "{\"nbformat\":4,\"cells\":[{\"cell_type\":\"code\",\"source\":[3]}]}".getBytes()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> SourceBlocks.notebook(
                "{\"nbformat\":4,\"cells\":[{\"cell_type\":\"raw\",\"source\":\"\"}]}".getBytes()))
                .hasMessageContaining("没有可用");
    }

    @Test
    void proseUsesOriginalPageNumbersAndReportsExcludedSourceMatches() {
        var parts = SourceBlocks.document(List.of("目录：缺失值", "", "分组聚合可以比较两组的非空计数。", "姓名与数据透视"), "页");
        var result = PythonExtractor.extract(parts);
        assertThat(result.draft().nodes()).singleElement().satisfies(n -> {
            assertThat(n.name()).isEqualTo("分组聚合");
            assertThat(n.location()).isEqualTo("第3页");
        });
        assertThat(result.review().excluded()).isOne();
    }

    @Test
    void tracksNamedKeyListsWithinAStraightLineAndExplainsWhereTheyCameFrom() throws IOException {
        var result = run("""
                keys = ['line', 'day']
                paired = trips.merge(alerts.dropna(), on=keys)
                """);
        assertThat(result.draft().nodes()).extracting(Node::name)
                .contains("列表与字典", "多键连接").doesNotContain("表连接");
        assertThat(result.review().matches()).anySatisfy(item -> {
            assertThat(item.code()).isEqualTo("LOCAL-MULTI");
            assertThat(item.detail()).contains("第1行", "keys", "2 个键");
        });
        for (String change : List.of("del keys", "keys = ['one']", "keys.pop()", "keys += ['x']",
                "keys[0] = 'other'", "keys.clear()", "for keys in other:\n    pass")) {
            var changed = run("keys = ['route', 'day']\n" + change + "\npaired = trips.merge(alerts, on=keys)");
            assertThat(changed.draft().nodes()).extracting(Node::name).as(change)
                    .contains("表连接").doesNotContain("多键连接");
        }
    }

    @Test
    void distinguishesAnOuterKeyFromNestedCallsAndQuotedColumnNamesInCourseNotes() {
        var result = PythonExtractor.extract(SourceBlocks.document(List.of(
                "trips.merge(f(on=['x', 'y']), on='day')",
                "trips.merge(alerts, on=['line,day'])",
                "trips.merge(alerts.dropna(), on=['line', 'day'])"),"页"));
        assertThat(result.review().matches()).extracting(PythonExtractor.Match::code)
                .contains("LOCAL-MULTI", "LOCAL-MERGE");
        var match = result.draft().nodes().stream().filter(n->n.name().equals("多键连接")).findFirst().orElseThrow();
        assertThat(match.location()).isEqualTo("第3页");
    }

    @Test
    void scannerCountsOnlyOuterListsEvenWithQuotesOrNestedExpressions() {
        var starts = List.of("right", "right.rename(columns={'a':'day'})", "nested(on=['a','b'])",
                "func('x,y)', 'on=[1,2]')", "right.dropna().copy()");
        var singles = List.of("'day'", "['route,day']", "['a\\'b,c',]", "[1]", "[') , ]']");
        var doubles = List.of("['route','day']", "[1,2,]", "[\"a, b\", \"')\"]");
        for (var arg : starts) {
            for (var label : List.of("on", "left_on", "right_on")) {
                for (var key : singles) assertKeys(arg, label, key, 1);
                for (var key : doubles) assertKeys(arg, label, key, 2);
                for (var key : List.of("dynamic", "list(a)", "[x for x in values]", "['a']+others", "[]"))
                    assertKeys(arg, label, key, 0);
            }
        }
    }

    private static void assertKeys(String data, String label, String key, int expected) {
        var code = data + ", how='inner', " + label + " = " + key + ", sort=False)";
        var info = MergeKeys.inspect(code, 0, code.length());
        assertThat(info.columns()).as(code).isEqualTo(expected);
        assertThat(code.substring(0, info.end())).endsWith(key);
    }
}
