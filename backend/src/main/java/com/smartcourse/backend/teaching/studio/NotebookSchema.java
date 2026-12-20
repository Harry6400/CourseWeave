package com.smartcourse.backend.teaching.studio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.StudioRequests.Design;
import java.util.*;
import java.util.function.Consumer;

/** Same validator for save and restore. Old notebooks may omit whole sections, never accept arbitrary payloads. */
final class NotebookSchema {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> ROOT = Set.of("draft","designs","rounds","observations","narration","timeline",
            "surveys","updates","research","practice");

    private NotebookSchema() {}

    static String encode(Map<String,Object> content) {
        if (content == null || !ROOT.containsAll(content.keySet())) throw invalid("备课记录");
        try {
            String raw = JSON.writeValueAsString(content);
            if (raw.length() > 400000) throw new BusinessException(413,"记录超过 40 万字符，请导出备份后整理");
            JsonNode book = JSON.readTree(raw);
            if (book.has("draft")) draft(book.get("draft"));
            if (book.has("designs")) rows(book,"designs",200,NotebookSchema::draft);
            if (book.has("narration")) rows(book,"narration",24,c -> texts(c,360,"code","caption"));
            if (book.has("observations")) rows(book,"observations",2000, r -> {
                texts(r,16000,"task","topic","alias","help","facts","date");
                if (r.has("id")) texts(r,100,"id");
                if (r.has("correction")) texts(r,200,"correction");
                for (var level : strings(r,"levels",5,5,10))
                    if (!Set.of("已展示","需练习","待核实").contains(level.asText())) throw invalid("观察等级");
            });
            if (book.has("rounds")) rows(book,"rounds",2000, r -> {
                texts(r,16000,"task","topic","question","action","date");
                int answered=number(r,"correct",100000)+number(r,"wrong",100000)+number(r,"unsure",100000);
                int total=number(r,"total",100000);
                if (total==0 || answered>total || number(r,"extra",100000)>answered) throw invalid("投票人数");
            });
            if (book.has("timeline")) rows(book,"timeline",1000,r -> {
                texts(r,16000,"action","date");
                int total=number(r,"total",1000);
                if (total==0 || number(r,"weeks",1000)==0) throw invalid("进度");
                number(r,"plan",total);
                number(r,"done",total);
            });
            if (book.has("surveys")) rows(book,"surveys",1000,r -> {
                texts(r,16000,"source","note","date");
                for (var field : List.of("targets","covered","missing","unknown")) strings(r,field,0,1000,160);
            });
            if (book.has("updates")) rows(book,"updates",1000,r ->
                    texts(r,16000,"title","url","published","topic","chapter","version","note"));
            if (book.has("practice")) practice(book);
            if (book.has("research")) research(book.get("research"));
            return raw;
        } catch (JsonProcessingException ex) {
            throw invalid("备课记录");
        }
    }

    private static void draft(JsonNode d) {
        texts(d,16000,"title","goal","statement","aiPolicy","probes","type","startAt","dueAt");
        if (!Set.of("HOMEWORK","EXAM","READING","CHECKIN","VIDEO").contains(d.get("type").asText())) throw invalid("任务类型");
        if (!d.path("graphVersion").isIntegralNumber() || !d.path("graphVersion").canConvertToLong())
            throw invalid("图谱版本");
        for (String key : List.of("knowledgeNodeIds","resourceIds")) {
            rows(d,key,key.equals("resourceIds")?50:100,id -> {
                if(!id.isIntegralNumber() || !id.canConvertToLong() || id.asLong()<=0) throw invalid(key);
            });
        }
        if (d.has("citations")) {
            var seen = new HashSet<JsonNode>();
            rows(d,"citations",100,c -> {
                if (!c.isObject() || c.size() != 6 || !seen.add(c)) throw invalid("追问出处");
                for (var key : List.of("resourceId", "nodeId", "version")) {
                    var value = c.path(key);
                    if (!value.isIntegralNumber() || !value.canConvertToLong() ||
                            value.longValue() < (key.equals("version") ? 0 : 1)) throw invalid("追问出处");
                }
                if (number(c,"revision",Integer.MAX_VALUE) == 0 || number(c,"fragmentNumber",Integer.MAX_VALUE) == 0)
                    throw invalid("追问出处");
                texts(c,512,"quote");
                if (c.path("quote").textValue().isBlank()) throw invalid("追问引文");
            });
        }
        if (!d.has("plan")) return;
        var plan=d.get("plan");
        rows(plan,"coverage",40,r -> {
            texts(r,16000,"goal");
            strings(r,"cells",3,3,1000);
            if(!r.path("checked").isBoolean()) throw invalid("覆盖确认");
        });
        var oral=plan.path("oral");
        texts(oral,1000,"topic","reason","outcome");
        number(oral,"seconds",86400);
        var prompts=strings(oral,"questions",0,5,1000);
        if(!prompts.isEmpty() && prompts.size()!=5) throw invalid("口试卡");
        var transfer=plan.path("transfer");
        texts(transfer,30,"algorithm","alias");
        number(transfer,"level",3);
        strings(transfer,"scenes",2,2,30);
        strings(transfer,"columns",4,4,30);
        strings(transfer,"hints",4,4,1000);
        strings(transfer,"results",5,5,30);
    }

    private static void practice(JsonNode book) {
        var practice=book.get("practice");
        Set<String> observations=new HashSet<>(), scheduled=new HashSet<>(), members=new HashSet<>();
        for (var r:book.path("observations")) {
            if (r.has("id") && !observations.add(r.get("id").asText())) throw invalid("重复观察编号");
        }
        rows(practice,"retests",2000,r -> {
            texts(r,16000,"source","due","variant","outcome","evidence","date");
            String id=r.get("source").asText();
            if (!observations.contains(id) || !scheduled.add(id)) throw invalid("复测来源");
            if(!Set.of("待复测","缺席","未作答","已作答待核实","独立通过","独立需练习").contains(r.get("outcome").asText()))
                throw invalid("复测状态");
        });
        rows(practice,"teams",500,r -> {
            texts(r,16000,"task");
            number(r,"round",2);
            for (var id:strings(r,"members",3,3,32))
                if (id.asText().isBlank() || !members.add(r.get("task").asText()+"\n"+id.asText().strip()))
                    throw invalid("小组成员");
            strings(r,"notes",9,9,16000);
            strings(r,"explanations",3,3,16000);
        });
    }

    private static void research(JsonNode lab) {
        texts(lab,500,"active");
        if (!lab.path("previous").isNull()) texts(lab,500,"previous");
        rows(lab,"rulings",500,r -> {
            texts(r,2000,"topic","data","observed","conclusion","condition","date");
            for (var side:List.of("left","right")) texts(r.path(side),2000,"source","claim");
        });
        rows(lab,"memos",1000,m -> {
            texts(m,500,"topic","kind","origin","next","date");
            if (!m.path("done").isBoolean() || m.has("excerpt") || m.has("transcript")) throw invalid("备忘");
        });
        rows(lab,"samples",12,NotebookSchema::sample);
        rows(lab,"history",30,r -> {
            sample(r.path("sample"));
            texts(r,500,"before","after","date");
            if (!r.path("live").isBoolean()) throw invalid("试验来源");
            for (var k:List.of("old","next")) {
                var score=r.path(k);
                number(score,"quotes",number(score,"nodes",150));
                number(score,"edits",999);
                for(var field:List.of("missing","extra","badCitations","cycles")) strings(score,field,0,150,21000);
            }
        });
    }

    private static void sample(JsonNode sample) {
        texts(sample,4000,"title","text");
        strings(sample,"expected",1,30,128);
    }

    private static void rows(JsonNode node,String key,int max,Consumer<JsonNode> validator) {
        var list=node.path(key);
        if (!list.isArray() || list.size()>max) throw invalid(key);
        list.forEach(validator);
    }
    private static JsonNode strings(JsonNode n,String key,int min,int max,int length) {
        rows(n,key,max,v -> { if(!v.isTextual()||v.textValue().length()>length) throw invalid(key); });
        var values=n.get(key);
        if(values.size()<min) throw invalid(key);
        return values;
    }
    private static void texts(JsonNode node,int max,String... fields) {
        for(String key:fields) {
            var v=node.path(key);
            if(!v.isTextual() || v.textValue().length()>max) throw invalid(key);
        }
    }
    private static int number(JsonNode node,String key,int max) {
        var value=node.path(key);
        if(!value.isIntegralNumber() || !value.canConvertToInt() || value.asInt()<0 || value.asInt()>max) throw invalid(key);
        return value.asInt();
    }
    private static BusinessException invalid(String name) {
        return new BusinessException(400,"请检查备课数据的内容或长度（"+name+"）");
    }

    // Return plain Java values across the HTTP boundary, never parser-specific tree objects.
    private static List<String> plainStrings(JsonNode values) {
        List<String> out = new ArrayList<>();
        values.forEach(value -> out.add(value.textValue()));
        return out;
    }

    /** Export only teaching material. Private oral assessments, aliases and outcomes never leave with a task. */
    static Map<String,Object> handoffPlan(Map<String,Object> content, Design design, List<String> topics) {
        JsonNode saved=JSON.valueToTree(content.get("draft"));
        ObjectNode sent=JSON.valueToTree(design);
        sent.remove("revision");
        ObjectNode current=JSON.createObjectNode();
        sent.fieldNames().forEachRemaining(k -> current.set(k,saved.path(k)));
        // Compare normalized JSON because the browser sends small integer IDs as Integer and Java records use Long.
        if (!sent.toString().equals(current.toString())) throw new BusinessException(409,"交接内容与本班保存的设计不符，请重新保存");
        if(!saved.has("plan")) return Map.of();
        var plan=saved.get("plan");
        var goals = new HashSet<>(design.goal().lines().map(String::strip).filter(g -> !g.isEmpty()).toList());
        List<Map<String,Object>> coverage=new ArrayList<>();
        for (var row:plan.path("coverage")) {
            if (!goals.remove(row.get("goal").asText())) continue;
            coverage.add(Map.of("goal",row.get("goal").asText(),"cells",plainStrings(row.get("cells")),"checked",row.get("checked").asBoolean()));
        }
        var questions = topics.contains(plan.at("/oral/topic").asText())
                ? plainStrings(plan.at("/oral/questions")) : List.<String>of();
        return Map.of("coverage",coverage,"questions",questions,
            "algorithm",plan.at("/transfer/algorithm").asText(),"scenes",plainStrings(plan.at("/transfer/scenes")),
            "columns",plainStrings(plan.at("/transfer/columns")),"hints",plainStrings(plan.at("/transfer/hints")));
    }
}
