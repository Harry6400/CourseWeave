package com.smartcourse.backend.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartcourse.backend.common.BusinessException;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.smartcourse.backend.service.ReviewLedger.encode;

class ReportAssessmentTest {
    private static final String EXERCISE="记录为 [6, 0, -9, 9, 9]。0 是真实记录，-9 表示缺测，求平均值。";
    private static final List<AiDocuments.Block> SUBMISSION=List.of(
        new AiDocuments.Block("第1段","if num > 0:"),
        new AiDocuments.Block("第2段","均值是8。"),
        new AiDocuments.Block("第3段","只测了正数。"));
    private static final String INPUT=encode(Map.of("submitText",SUBMISSION,"requirement",EXERCISE,
        "knowledgePoints",List.of(),"reviewHistory",List.of("旧意见"),"teacherNote",""));

    @Test void zeroDoesNotChangeTotalOrPeaks(){
        var facts=SeriesCheck.verify(EXERCISE);
        assertTrue(facts.contains("共 4 项，合计 24，均值 6，最大值 9 在位置 [4, 5]"));
        assertTrue(facts.contains("只剩 3 项，均值变为 8"));
        assertTrue(facts.contains("合计、最大值和最高项的原位置不变"));
        assertTrue(SeriesCheck.verify(EXERCISE.replace("6, 0, -9, 9, 9","0,-9,0")).contains("均无定义"));
    }
    @Test void ambiguousOrUnspecifiedDataAreNotInterpreted(){
        for(String task:List.of("计算平均值",EXERCISE+"另有[3,4]",EXERCISE.replace("-9 表示","-7 表示"),
            EXERCISE.replace("真实","未知"),EXERCISE.replace("6,","-2,"),EXERCISE+"，-8 为缺失"))
            assertEquals("",SeriesCheck.verify(task));
    }
    @Test void freshAssessmentIgnoresPriorOpinionsButRetainsStudentCode(){
        ObjectNode body=(ObjectNode)DeepSeekClient.requestBody(AiScene.HOMEWORK,"仅输出符合以下结构的 JSON ",INPUT,2500);
        ReportAssessment.prepare(body,INPUT,true);
        assertFalse(body.path("input").asText().contains("旧意见"));
        assertTrue(body.path("input").asText().contains("if num > 0:"));
        assertTrue(body.path("instructions").asText().contains("合计 24"));
        assertTrue(body.at("/text/format/schema/properties/deductions/items/properties/cause/enum").size()>0);
        assertFalse(AiScene.HOMEWORK.schema.path("properties").has("deductions"));
    }
    private static Map<String,Object> problem(String cause,int loss,String quote){
        return Map.of("cause",cause,"loss",loss,"issue","核对"+cause,"fix","补充验证","evidence",quote);
    }
    private static Map<String,Object> grade(List<?> causes){
        var assessments=GradingRules.CODES.stream().map(code->Map.of("dimensionCode",code,
            "score",0,"strengths","描述了处理过程","evidence","均值是8。")).toList();
        String raw=encode(Map.of("dimensions",assessments,"deductions",causes,"knowledgePoints",List.of(),
            "reviewFlags",List.of(),"overallComment","核对处理过程","teacherReply","请核实。"));
        return GradingRules.report(ReportAssessment.settle(raw,INPUT,true),GradingRules.defaults(),
            BigDecimal.valueOf(50),SUBMISSION,Map.of(),"正文",true);
    }
    @Test void repeatedRootCauseCountsOnceEvenWithDifferentExcerpts(){
        var result=grade(List.of(problem("FILTER",40,"if num > 0:"),problem("FILTER",30,"均值是8。")));
        assertEquals(new BigDecimal("44.00"),result.get("score"));
        assertEquals(1,((List<?>)result.get("issues")).size());
        var dims=ReviewLedger.JSON.valueToTree(result.get("dimensions"));
        assertEquals(60,dims.get(2).get("score").asInt());
        assertEquals("第1段",dims.get(2).get("location").asText());
        assertEquals(100,dims.get(0).get("score").asInt());
        assertEquals(100,dims.get(1).get("score").asInt());
    }
    @Test void independentTestDefectIsCountedSeparately(){
        assertEquals(new BigDecimal("42.50"),grade(List.of(problem("FILTER",40,"if num > 0:"),
            problem("TEST",20,"只测了正数。"))).get("score"));
        assertEquals(new BigDecimal("50.00"),grade(List.of()).get("score"));
    }
    @Test void unsupportedUnverifiedOrInvalidDefectsDoNotProduceMarks(){
        for(var p:List.of(problem("FILTER",20,"不存在的引文"),problem("FILTER",101,"均值是8。"),
            problem("UNKNOWN",10,"均值是8。"),problem("OFF_TOPIC",100,"均值是8。")))
            assertThrows(BusinessException.class,()->grade(List.of(p)));
    }

    private static final String PROGRAM="""
        def keep(seq):
            ids, vals = [], []
            for pos, z in enumerate(seq):
                if z > 0:
                    ids.append(pos + 1)
                    vals.append(z)
            return ids, vals
        x, y = keep([6, 0, -9, 9, 9])
        mean = sum(y) / len(y)
        plt.bar(x, y)
        """;
    private static String withProgram(String code){
        return encode(Map.of("submitText",List.of(new AiDocuments.Block("正文",code)), "requirement",EXERCISE));
    }
    @Test void traceDistinguishesSparsePositionsFromWrongLabelPairing(){
        var kept=SeriesCheck.trace(AiOutput.object(withProgram(PROGRAM)));
        assertTrue(kept.filtering()&&kept.preservesPositions());
        assertEquals("if z > 0:",kept.evidence());
        assertTrue(kept.issue().contains("均值变为 8"));
        var code="""
            def subset(seq):
                out = []
                for n in seq:
                    if n != -9:
                        out.append(n)
                return out
            seq2 = subset([6, 0, -9, 9, 9])
            key = "A B C D E".split()
            plt.bar(key[:len(seq2)], seq2)
            """;
        var check=SeriesCheck.trace(AiOutput.object(withProgram(code)));
        assertFalse(check.filtering());
        assertTrue(check.issue().contains("来自 D，却标为 C"));
        assertNull(SeriesCheck.trace(AiOutput.object(withProgram(code.replace("6, 0,","7, 0,")))));
        assertNull(SeriesCheck.trace(AiOutput.object(withProgram(PROGRAM.replace("z > 0","z >= 0")))));
        assertNull(SeriesCheck.trace(AiOutput.object(withProgram(PROGRAM.replace("vals.append(z)","vals.append(z + 1)")))));
    }
    @Test void rejectFabricatedAlignmentAndMergeRelatedMeanWithFilter(){
        String input=withProgram(PROGRAM);
        var dims=GradingRules.CODES.stream().map(code->Map.of("dimensionCode",code,"strengths","有实现","evidence","return ids, vals")).toList();
        var loss=List.of(problem("FILTER",40,"if z > 0:"),problem("ALIGNMENT",25,"plt.bar(x, y)"),
            Map.of("cause","CALCULATION","loss",20,"issue","筛选导致均值偏高","fix","修改筛选","evidence","sum(y) / len(y)"));
        String raw=encode(Map.of("dimensions",dims,"deductions",loss,"knowledgePoints",List.of(),
            "reviewFlags",List.of(),"overallComment","核对处理过程","teacherReply","待核对"));
        var result=AiOutput.object(ReportAssessment.settle(raw,input,true));
        assertEquals(100,result.at("/dimensions/1/score").asInt());
        assertEquals(60,result.at("/dimensions/2/score").asInt());
        assertEquals(1,result.path("issues").size());
        assertTrue(result.path("teacherReply").asText().contains("最高项的原位置不变"));
    }
}
