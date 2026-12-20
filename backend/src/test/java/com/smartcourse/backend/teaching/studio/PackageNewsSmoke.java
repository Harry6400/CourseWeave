package com.smartcourse.backend.teaching.studio;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in only. Reads the public PyPI feed without credentials or classroom data. */
class PackageNewsSmoke {
    @Test void readsPublicReleaseFeed() {
        var rows = PackageNews.recent("pandas");
        assertThat(rows).isNotEmpty().allSatisfy(row -> {
            assertThat(row.url()).startsWith("https://pypi.org/project/pandas/");
            assertThat(row.published()).matches("[0-9]{4}-[0-9]{2}-[0-9]{2}");
        });
    }
}
