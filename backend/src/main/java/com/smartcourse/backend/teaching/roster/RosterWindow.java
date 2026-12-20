package com.smartcourse.backend.teaching.roster;

import com.smartcourse.backend.common.PageResult;
import java.util.List;
import org.springframework.data.domain.PageRequest;

/** 教师端现有批量选择器最多一次读取 1000 项。用 long 计算偏移，越界页直接返回空列表。 */
public record RosterWindow(int page, int size) {
    public static RosterWindow of(Integer page, Integer size) {
        return new RosterWindow(Math.max(1, page == null ? 1 : page),
                Math.min(1000, Math.max(1, size == null ? 10 : size)));
    }

    public PageRequest request() {
        return PageRequest.of(page - 1, size);
    }

    public boolean beyond(long total) {
        return request().getOffset() >= total;
    }

    public <T> List<T> slice(List<T> rows) {
        int from = (int) Math.min(request().getOffset(), rows.size());
        return rows.subList(from, (int) Math.min((long) from + size, rows.size()));
    }

    public <T> PageResult<T> result(List<T> rows, long total) {
        return new PageResult<>(rows, page, size, total);
    }
}
