package com.smartcourse.backend.teaching.studio;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PackageNewsTest {
    @Test
    void readsOnlyAllowedProjectLinks() throws Exception {
        String feed="""
                <rss><channel>
                <item><title>3.0.0</title><link>https://pypi.org/project/pandas/3.0.0/</link>
                <pubDate>Wed, 21 Jan 2026 09:00:00 GMT</pubDate></item>
                <item><link>https://example.org/</link></item></channel></rss>
                """;
        assertThat(PackageNews.parse("pandas",feed.getBytes(StandardCharsets.UTF_8))).singleElement()
            .satisfies(r->assertThat(r.published()).isEqualTo("2026-01-21"));
        assertThatThrownBy(()->PackageNews.recent("other")).hasMessageContaining("未开放");
    }
}
