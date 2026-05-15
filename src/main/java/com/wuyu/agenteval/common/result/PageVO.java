package com.wuyu.agenteval.common.result;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageVO<T> {

    private Integer pageNo;

    private Integer pageSize;

    private Long total;

    private Long totalPages;

    private List<T> list;

    public static <T> PageVO<T> of(Integer pageNo, Integer pageSize, Long total, List<T> list) {
        long safeTotal = total == null ? 0L : total;
        long safeTotalPages = safeTotal == 0L ? 0L : (safeTotal + pageSize - 1) / pageSize;
        return PageVO.<T>builder()
                .pageNo(pageNo)
                .pageSize(pageSize)
                .total(safeTotal)
                .totalPages(safeTotalPages)
                .list(list)
                .build();
    }

    public static <T> PageVO<T> empty(Integer pageNo, Integer pageSize) {
        return of(pageNo, pageSize, 0L, List.of());
    }
}
