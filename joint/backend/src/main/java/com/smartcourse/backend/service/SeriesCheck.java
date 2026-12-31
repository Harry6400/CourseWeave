package com.smartcourse.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;

/** Arithmetic on explicit teacher data. Match only bounded, literal Python data flows; never run student code. */
final class SeriesCheck {
    private SeriesCheck(){}
    private static final Pattern LIST=Pattern.compile("\\[\\s*(-?\\d{1,9}(?:\\s*[,，]\\s*-?\\d{1,9}){1,59})\\s*]");
    private static final Pattern MISSING=Pattern.compile("(?<![\\d.])(-\\d{1,9})\\s*(?:表示|代表|为)\\s*(?:缺测|缺失|无记录)");
    private static final Pattern ZERO=Pattern.compile("(?<![\\d.\\-])0\\s*(?:是|为|表示|代表)\\s*(?:真实|有效)(?:值|记录|数据)");
    private record Sample(List<Integer> values,int marker,List<Integer> valid,List<Integer> zeros,
                          long total,int peak,List<Integer> highest){
        String reference(){
            return "按题干验算（位置从 1 开始）：排除 "+marker+"，保留位置 "+valid+"，共 "+valid.size()
                +" 项，合计 "+total+"，均值 "+average(total,valid.size())+"，最大值 "+peak+" 在位置 "+highest+"。";
        }
        String withoutZeros(){
            if(peak==0)return "若再排除零，样本为空，均值和最大值均无定义。";
            int positive=valid.size()-zeros.size();
            return "若误删位置 "+zeros+" 的零值，只剩 "+positive+" 项，均值变为 "+average(total,positive)
                +"，合计、最大值和最高项的原位置不变。";
        }
    }
    private static Sample sample(String task){
        var list=LIST.matcher(task);
        var missing=MISSING.matcher(task);
        if(!list.find()||!missing.find()||!ZERO.matcher(task).find()||!task.contains("平均"))return null;
        var values=numbers(list.group(1));
        int marker=Integer.parseInt(missing.group(1));
        if(marker>=0||missing.find()||list.find()||task.indexOf('[')!=task.lastIndexOf('['))return null;
        long total=0;
        int peak=0;
        List<Integer> valid=new ArrayList<>(),zeros=new ArrayList<>(),highest=new ArrayList<>();
        for(int i=0;i<values.size();i++){
            int v=values.get(i);
            if(v==marker)continue;
            if(v<0)return null;
            valid.add(i+1);
            if(v==0)zeros.add(i+1);
            if(v>peak){highest.clear();peak=v;}
            if(v==peak)highest.add(i+1);
            total+=v;
        }
        if(valid.isEmpty()||zeros.isEmpty()||valid.size()==values.size())return null;
        return new Sample(values,marker,valid,zeros,total,peak,highest);
    }
    static String verify(String task){
        Sample a=sample(task);
        return a==null?"":a.reference()+a.withoutZeros();
    }
    private static List<Integer> numbers(String s){
        return Arrays.stream(s.split("\\s*[,，]\\s*")).map(Integer::valueOf).toList();
    }
    private static String average(long total,int count){
        return BigDecimal.valueOf(total).divide(BigDecimal.valueOf(count),6,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    record Finding(boolean filtering,String evidence,String issue,String fix,String reference,boolean preservesPositions){}
    private static final Pattern DEF=Pattern.compile("def (\\w+)\\((\\w+)\\):");
    private static final Pattern KEEP=Pattern.compile("if\\s+(\\w+)\\s*(>|!=|>=)\\s*(-?\\d{1,9})\\s*:");
    private static final Pattern APPEND=Pattern.compile("(\\w+)\\.append\\((\\w+)\\)");
    private static final Pattern CALL=Pattern.compile("(?:(\\w+),)?(\\w+)=(\\w+)\\((\\[[,0-9-]+])\\)");
    private static final Pattern BAR=Pattern.compile("(?:\\w+\\.)?bar\\((\\w+)\\[:len\\((\\w+)\\)\\],\\s*\\2\\)");
    static Finding trace(JsonNode data){
        var sample=sample(data.path("requirement").asText());
        if(sample==null||sample.peak==0)return null;
        var lines=new ArrayList<String>();
        for(var b:data.path("submitText"))b.path("text").asText().lines().map(String::strip).filter(s->!s.isBlank()).forEach(lines::add);
        // Ambiguous, multi-function and transformed inputs stay with the ordinary rubric.
        if(lines.stream().filter(s->s.startsWith("def ")).count()!=1||lines.stream().filter(s->s.startsWith("if ")).count()!=1)return null;
        if(lines.stream().anyMatch(s->s.contains("\"\"\"")||s.contains("'''")))return null;
        for(int i=0;i+5<lines.size();i++){
            var def=DEF.matcher(lines.get(i));
            if(!def.matches())continue;
            String fn=def.group(1),input=def.group(2);
            for(int j=i+2;j<=Math.min(i+4,lines.size()-4);j++){
                var filter=KEEP.matcher(lines.get(j));
                if(!filter.matches())continue;
                String name=filter.group(1),op=filter.group(2);
                int bound=Integer.parseInt(filter.group(3));
                String loop=lines.get(j-1).replace(" ","");
                var indexed=Pattern.compile("for(\\w+),"+name+"inenumerate\\("+input+"(,1)?\\):").matcher(loop);
                boolean indexedLoop=indexed.matches();
                if(!loop.equals("for"+name+"in"+input+":")&&!indexedLoop)continue;
                int k=j+1;
                if(lines.get(k).contains(".append(")&&!APPEND.matcher(lines.get(k)).matches())k++;
                var add=APPEND.matcher(lines.get(k));
                if(!add.matches()||!name.equals(add.group(2)))continue;
                String out=add.group(1);
                String returned=lines.get(k+1).replace(" ","");
                if(!returned.matches("return(?:\\w+,)?"+out))continue;
                if(lines.subList(i+1,j-1).stream().noneMatch(s->s.replace(" ","").equals(out+"=[]")
                    ||s.replace(" ","").matches("\\w+,"+out+"=\\[\\],\\[\\]")))continue;
                for(int n=k+2;n<lines.size();n++){
                    var call=CALL.matcher(lines.get(n).replace(" ",""));
                    if(!call.matches()||!fn.equals(call.group(3)))continue;
                    var a=LIST.matcher(call.group(4));
                    if(!a.matches()||!numbers(a.group(1)).equals(sample.values))continue;
                    String v=call.group(2),x=call.group(1);
                    if(op.equals(">")&&bound==0 && n+1<lines.size()
                        && lines.get(n+1).replace(" ","").matches("\\w+=sum\\("+v+"\\)/len\\("+v+"\\)")){
                        boolean placed=false;
                        if(indexedLoop&&x!=null&&k==j+2&&n+2<lines.size()&&returned.contains(",")){
                            String index=indexed.group(1)+(indexed.group(2)==null?"+1":"");
                            String axis=returned.substring(6,returned.indexOf(','));
                            placed=lines.get(j+1).replace(" ","").equals(axis+".append("+index+")")
                                &&lines.get(n+2).replace(" ","").matches("(?:\\w+\\.)?bar\\("+x+","+v+"(?:,.*)?\\)");
                        }
                        return new Finding(true,lines.get(j),sample.withoutZeros().replace("若误删","条件误删"),
                            "只排除缺测标记 "+sample.marker+"，让零值参与计数。",sample.reference(),placed);
                    }
                    if(!(op.equals("!=")&&bound==sample.marker||op.equals(">=")&&bound==0))continue;
                    if(n+2>=lines.size())continue;
                    var bar=BAR.matcher(lines.get(n+2));
                    if(!bar.matches()||!bar.group(2).equals(v))continue;
                    var labels=Pattern.compile(bar.group(1)+"\\s*=\\s*[\"']([\\w\\s]+)[\"']\\.split\\(\\)").matcher(lines.get(n+1));
                    if(!labels.matches())continue;
                    String[] names=labels.group(1).split("\\s+");
                    if(names.length!=sample.values.size())continue;
                    for(int m=0;m<sample.valid.size();m++){
                        int actual=sample.valid.get(m)-1;
                        if(actual==m)continue;
                        return new Finding(false,lines.get(n+2),"数值筛选正确，标签却只截取前 "+sample.valid.size()
                            +" 项。第 "+(m+1)+" 根柱的值 "+sample.values.get(actual)+" 来自 "+names[actual]+"，却标为 "+names[m]+"。均值不受影响。",
                            "筛选时同时保留原位置，用它取对应的横轴标签。",sample.reference(),false);
                    }
                }
            }
        }
        return null;
    }
}
