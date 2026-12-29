package com.smartcourse.backend.service;

import java.util.*;
import java.util.regex.Pattern;
import static com.smartcourse.backend.service.LessonExtraction.*;

/** Keep the original paragraph positions. Classify before splitting into preview batches. */
final class CourseMarkdown {
    private static final Pattern FENCE=Pattern.compile("^(`{3,}|~{3,})(.*)$");
    private static final Pattern LINK=Pattern.compile("^先修关系[：:]\\s*([^→]+?)\\s*(?:→|->)\\s*([^→]+?)\\s*$");
    private final Set<String> hidden=new HashSet<>(), python=new HashSet<>();
    private final Map<String,List<String>> declarations=new HashMap<>();
    private boolean headings;

    CourseMarkdown(String filename,List<Source> parts){
        if(!filename.toLowerCase(Locale.ROOT).endsWith(".md"))return;
        String fence=null;
        boolean isPython=false;
        for(var part:parts){
            String text=part.text().strip(), key=part.location();
            var marker=FENCE.matcher(text);
            if(fence!=null){
                if(marker.matches() && marker.group(1).startsWith(fence) && marker.group(2).isBlank()){
                    fence=null;
                    hidden.add(key);
                }else if(isPython && !text.startsWith("#"))python.add(key);
                else hidden.add(key);
            }else if(marker.matches()){
                fence=marker.group(1);
                isPython=marker.group(2).strip().matches("(?i)(py|python3?)?");
                hidden.add(key);
            }else if(text.startsWith("先修关系：") || text.startsWith("先修关系:")){
                hidden.add(key);
                var link=LINK.matcher(text);
                if(link.matches())declarations.put(key,List.of(norm(link.group(1)),norm(link.group(2))));
            }else if(text.startsWith("#"))headings=true;
        }
    }
    boolean hidden(Source part){return hidden.contains(part.location());}
    boolean python(Source part){return python.contains(part.location());}
    boolean title(Source part){
        return !hidden(part) && !python(part) && (!headings || part.text().startsWith("#"));
    }
    void connect(List<Source> parts,Collection<Candidate> nodes,Set<Link> links){
        if(declarations.isEmpty())return;
        var codes=new HashMap<String,String>();
        for(var node:nodes)codes.merge(norm(node.name()),node.code(),(a,b)->"");
        for(var part:parts){
            var pair=declarations.get(part.location());
            if(pair==null)continue;
            String from=codes.getOrDefault(pair.get(0),""),to=codes.getOrDefault(pair.get(1),"");
            if(!from.isEmpty() && !to.isEmpty() && !from.equals(to))
                links.add(new Link(from,to,"PREREQUISITE"));
        }
    }
}
