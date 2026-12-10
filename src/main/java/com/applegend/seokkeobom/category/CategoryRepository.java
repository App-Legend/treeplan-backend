package com.applegend.seokkeobom.category;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByOrderBySortOrderAsc();

    /** 팀이 정한 기본 카테고리 */
    List<Category> findByOwnerIdIsNullOrderBySortOrderAsc();

    long countByOwnerIdIsNull();

    /** 한 사용자가 만든(지우지 않은) 카테고리 */
    List<Category> findByOwnerIdAndDeletedFalseOrderByIdAsc(Long ownerId);
}
