package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.teaching.extraction.MergeKeys;

import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Fragment;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Hit;
import java.util.*;
import java.util.regex.Pattern;

/** Scans original UTF-16 offsets against a prefix index scoped to this upload. Never runs submitted code. */
final class PythonEvidenceRanker {
    private static final int LIMIT = 4;
    private static final Map<String,List<String>> ALIASES = Map.ofEntries(
            Map.entry("多键连接", List.of("merge(", "多键合并", "双键连接")),
            Map.entry("缺失值", List.of(".fillna(", ".dropna(", ".isna(", ".isnull(", "pd.NA")),
            Map.entry("分组聚合", List.of(".groupby(")),
            Map.entry("数据去重", List.of(".drop_duplicates(", ".duplicated(")),
            Map.entry("异常处理", List.of("except:", "try:")),
            Map.entry("循环结构", List.of("for:", "while:")),
            Map.entry("函数定义", List.of("def:")),
            Map.entry("文件读取", List.of("open(", "read_csv(", "read_excel(", "read_json(")),
            Map.entry("数据可视化", List.of("matplotlib", "plt.", ".plot(", "seaborn")),
            Map.entry("数据框", List.of("DataFrame(")),
            Map.entry("条件筛选", List.of(".query(", ".isin(")));

    private static final Pattern BLOCK = Pattern.compile(
            "(?:for\\s+[^:]{1,80}?\\s+in\\s+[^:]{1,100}|while\\s+[^:]{1,120}|def\\s+\\w+\\s*\\([^:]{0,120}\\)[^:]{0,40}|try|except(?:\\s+[^:]{1,80})?)\\s*:");
    private static final Pattern INNER = Pattern.compile("how\\s*=\\s*(['\"])inner\\1");
    private static final Pattern LEFT = Pattern.compile("how\\s*=\\s*(['\"])left\\1");
    private static final Pattern CONTENTS = Pattern.compile(
            "(?i)^(?:目\\s*录|索引|table of contents|contents)(?:\\s|[:：]|$)|(?:\\.{3,}|…{2,}|·{3,})\\s*\\d+");
    private static final Pattern TEACHING = Pattern.compile("例如|示例|比如|为什么|如何|用于|检查|验证|避免|注意|通过|如果|结果|练习");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private enum Strength { HEADING, AMBIGUOUS, NAMED, EXPLANATION, CODE }

    private static final class Prefix {
        final Map<Character,Prefix> next = new HashMap<>();
        final List<Term> endings = new ArrayList<>();

        void add(Term term) {
            Prefix p = this;
            for (int i = 0; i < term.token.length(); i++) {
                char c = Character.toLowerCase(term.token.charAt(i));
                p = p.next.computeIfAbsent(c, ignored -> new Prefix());
            }
            p.endings.add(term);
        }

        void scan(Fragment part) {
            String text = part.text();
            for (int start = 0; start < text.length(); start++) {
                Prefix p = this;
                for (int pos = start; pos < text.length(); pos++) {
                    p = p.next.get(Character.toLowerCase(text.charAt(pos)));
                    if (p == null) break;
                    for (Term term : p.endings) term.consider(part, start, pos + 1);
                }
            }
        }
    }

    private record Term(String token, char syntax, Ranking ranking) {
        static Term alias(String form, Ranking ranking) {
            char suffix = form.charAt(form.length() - 1);
            return "(:=".indexOf(suffix) >= 0
                    ? new Term(form.substring(0, form.length() - 1), suffix, ranking)
                    : new Term(form, ' ', ranking);
        }

        void consider(Fragment part, int start, int end) {
            String text = part.text();
            if (start > 0 && identifier(text.charAt(start - 1)) && identifier(text.charAt(start))) return;
            if (end < text.length() && identifier(text.charAt(end - 1)) && identifier(text.charAt(end))) return;
            Strength strength = Strength.NAMED;
            int evidenceEnd = end;
            int limit = Math.min(text.length(), end + 240);
            if (syntax == '(') {
                while (end < limit && Character.isWhitespace(text.charAt(end))) end++;
                if (end >= limit || text.charAt(end++) != '(') return;
                strength = Strength.CODE;
                if (token.equals("merge")) {
                    // Keep a bare merge as a low-priority lead. A literal single key is not a multi-key example.
                    var keys = MergeKeys.inspect(text, end, limit);
                    if (keys.columns() == 0) strength = Strength.AMBIGUOUS;
                    else if (keys.columns() == 1) return;
                    else evidenceEnd = keys.end(); // Keep the actual matching columns in the quotation.
                }
            } else if (syntax == ':') {
                if (!BLOCK.matcher(text).region(start, limit).lookingAt()) return;
                strength = Strength.CODE;
            } else if (syntax == '=' || syntax == 'L') {
                var match = (syntax == '=' ? INNER : LEFT).matcher(text).region(start, limit);
                if (!match.lookingAt()) return;
                end = match.end();
                strength = Strength.CODE;
            }

            int span = Math.max(end, evidenceEnd) - start;
            String context = MaterialEvidence.excerpt(text, start, span, 72);
            if (strength == Strength.NAMED) {
                if (CONTENTS.matcher(context).find()) return;
                if (text.length() - token.length() < 4) strength = Strength.HEADING;
                else if (TEACHING.matcher(context).find()) strength = Strength.EXPLANATION;
            }
            ranking.offer(part, start, end, span, context, strength);
        }

        private static boolean identifier(char c) {
            return c == '_' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9';
        }
    }

    private record Match(Hit hit, Strength strength, String fingerprint) {}

    private static final class Ranking {
        final KnowledgeNode node;
        final List<Match> best = new ArrayList<>(LIMIT + 1);

        Ranking(KnowledgeNode node) { this.node = node; }

        void offer(Fragment part, int start, int end, int span, String context, Strength strength) {
            int slot = 0;
            while (slot < best.size() && best.get(slot).strength.compareTo(strength) >= 0) slot++;
            if (slot >= LIMIT) return;

            String quote = MaterialEvidence.excerpt(part.text(), start, span, 26);
            String fingerprint = SPACE.matcher(quote.strip()).replaceAll(" ");
            // Ties retain source order. UI confirmations address one candidate per node and physical fragment.
            for (int i = 0; i < best.size(); i++) {
                var earlier = best.get(i);
                if (earlier.hit.number() == part.number() || earlier.fingerprint.equals(fingerprint)) {
                    if (i < slot) return;
                    best.remove(i);
                    break;
                }
            }
            var hit = new Hit(node.getId(), node.getNodeName(), part.text().substring(start, end),
                    part.number(), part.location(), part.second(), quote, context);
            best.add(slot, new Match(hit, strength, fingerprint));
            if (best.size() > LIMIT) best.remove(LIMIT);
        }
    }

    static List<Hit> match(List<Fragment> parts, List<KnowledgeNode> nodes) {
        var index = new Prefix();
        var rankings = new ArrayList<Ranking>();
        for (var node : nodes) {
            if (!"CONFIRMED".equals(node.getStatus()) || node.getNodeName() == null) continue;
            String name = node.getNodeName().strip();
            if (name.isEmpty()) continue;
            var ranking = new Ranking(node);
            rankings.add(ranking);
            index.add(new Term(name, ' ', ranking));
            // A graph label may describe the outcome, while a lecturer says just "左连接".
            // Only assign the short spoken term to a single, explicit join type.
            boolean left = name.contains("左连接"), inner = name.contains("内连接");
            if (left != inner && !name.contains("右连接") && !name.contains("外连接")) {
                var shortName = left ? "左连接" : "内连接";
                if (!name.equals(shortName)) index.add(new Term(shortName,' ',ranking));
                index.add(new Term(left ? "left join" : "inner join",' ',ranking));
                index.add(new Term("how",left ? 'L' : '=',ranking));
            }
            ALIASES.forEach((key, aliases) -> {
                if (name.contains(key)) aliases.forEach(alias -> index.add(Term.alias(alias, ranking)));
            });
        }
        if (rankings.isEmpty()) return List.of();
        parts.forEach(index::scan);
        var hits = new ArrayList<Hit>();
        for (Ranking ranking : rankings) for (Match match : ranking.best) hits.add(match.hit);
        return hits;
    }

    private PythonEvidenceRanker() {}
}
