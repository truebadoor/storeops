package ru.storeops.core.shared.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PageRequestTest {

    @Test
    void clampsNegativePageAndZeroSizeToDefaults() {
        var request = ru.storeops.core.shared.application.PageRequest.of(-5, 0);
        assertThat(request.page()).isZero();
        assertThat(request.size()).isEqualTo(20); // default page size
    }

    @Test
    void clampsSizeToMaximum() {
        var request = ru.storeops.core.shared.application.PageRequest.of(0, 10_000);
        assertThat(request.size()).isEqualTo(100);
    }

    @Test
    void convertsToSpringPageable() {
        Pageable pageable = ru.storeops.core.shared.application.PageRequest.of(2, 25).toPageable();
        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(25);
    }

    @Test
    void mapsSpringPageToResponse() {
        var springPage = new PageImpl<>(List.of("a", "b"), Pageable.ofSize(2), 5);
        var response = PageResponse.from(springPage);

        assertThat(response.content()).containsExactly("a", "b");
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    void sortByFieldIsAppliedToPageable() {
        var request = new ru.storeops.core.shared.application.PageRequest(0, 20, List.of(new SortOrder("createdAt", Sort.Direction.DESC)));
        var pageable = request.toPageable();
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
