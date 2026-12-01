package com.example.admin.api;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * 목록 응답의 공통 모양. Spring의 Page 객체를 그대로 내보내면 응답 모양이 라이브러리에 묶이므로
 * 필요한 값만 담은 record로 바꿔 내보낸다. 결과가 없으면 items는 빈 배열, totalPages는 0이다.
 *
 * @param page 0부터 시작하는 현재 페이지 번호
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages)
{
    public static <S, T> PageResponse<T> from(Page<S> source, Function<S, T> mapper)
    {
        return new PageResponse<>(
                source.getContent().stream().map(mapper).toList(),
                source.getNumber(),
                source.getSize(),
                source.getTotalElements(),
                source.getTotalPages());
    }
}
