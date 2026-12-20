package com.smartcourse.backend.teaching.studio;

import com.smartcourse.backend.common.BusinessException;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

public final class PackageNews {
    private PackageNews() {}
    public record Release(String title, String url, String published) {}
    private record Cached(Instant expires, List<Release> items) {}
    private static final Map<String,Cached> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> ALLOWED = Set.of("pandas","numpy","matplotlib","scikit-learn");
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public static List<Release> recent(String project) {
        if (!ALLOWED.contains(project)) throw new BusinessException(400, "未开放此项目");
        return CACHE.compute(project, (key,old) -> {
            if (old != null && old.expires().isAfter(Instant.now())) return old;
            var url = URI.create("https://pypi.org/rss/project/" + key + "/releases.xml");
            var req = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(6)).GET().build();
            try {
                var result = CLIENT.send(req,HttpResponse.BodyHandlers.ofByteArray());
                if (result.statusCode()!=200) throw new java.io.IOException();
                return new Cached(Instant.now().plusSeconds(900),parse(key,result.body()));
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                throw new BusinessException(502,"暂时无法读取 PyPI，请手动添加有出处的版本记录");
            }
        }).items();
    }

    static List<Release> parse(String project, byte[] bytes) throws Exception {
        if(bytes.length>512000) throw new java.io.IOException("feed too large");
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        var doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        var items = doc.getElementsByTagName("item");
        var entries = new ArrayList<Release>();
        for(int i=0;i<items.getLength()&&entries.size()<6;i++) {
            var item=(Element)items.item(i);
            var url=item.getElementsByTagName("link").item(0).getTextContent().strip();
            if(!url.startsWith("https://pypi.org/project/"+project+"/")) continue;
            var title=item.getElementsByTagName("title").item(0).getTextContent().strip();
            var date=item.getElementsByTagName("pubDate").item(0).getTextContent().strip();
            entries.add(new Release(project+" "+title,url,ZonedDateTime.parse(date,DateTimeFormatter.RFC_1123_DATE_TIME).toLocalDate().toString()));
        }
        return List.copyOf(entries);
    }
}
