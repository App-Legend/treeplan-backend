package com.applegend.seokkeobom.category;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

public interface PinnedWordRepository extends JpaRepository<PinnedWord, Long> {
    /** 고정한 순서대로 */
    List<PinnedWord> findBySessionIdAndCategoryIdOrderByIdAsc(Long sessionId, Long categoryId);

    @Transactional
    @Modifying
    @Query("delete from PinnedWord p where p.sessionId = :sessionId and p.categoryId = :categoryId and p.text = :text")
    int deleteOne(@Param("sessionId") Long sessionId, @Param("categoryId") Long categoryId, @Param("text") String text);

    /** 트리 초기화 뒤: 남긴 단어가 아닌 고정은 지운다 (keepTexts 가 비면 모두) */
    @Transactional
    @Modifying
    @Query("delete from PinnedWord p where p.sessionId = :sessionId and p.categoryId = :categoryId")
    int deleteAll(@Param("sessionId") Long sessionId, @Param("categoryId") Long categoryId);

    @Transactional
    @Modifying
    @Query("delete from PinnedWord p where p.sessionId = :sessionId and p.categoryId = :categoryId "
            + "and p.text not in :keepTexts")
    int deleteExcept(@Param("sessionId") Long sessionId, @Param("categoryId") Long categoryId,
                     @Param("keepTexts") Collection<String> keepTexts);
}
