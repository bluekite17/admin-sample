package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * 목록 API가 함께 쓰는 페이지 입력 규칙. 페이지 번호는 0부터 시작하고, 한 번에 가져올 수 있는 수는 1 이상
 * {@value #MAX_PAGE_SIZE} 이하다. 규칙을 어기면 입력 오류(400)다.
 */
final class PageRules
{
    static final int MAX_PAGE_SIZE = 100;

    private PageRules()
    {
    }

    /** 규칙을 확인하고, 정렬을 포함한 페이지 요청을 만든다. */
    static Pageable pageable(int page, int size, Sort sort)
    {
        if (page < 0)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "page must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT,
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size, sort);
    }
}
