package com.applegend.seokkeobom.common;

import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 단어 목록을 DB 한 칸(JSON 문자열)에 저장하고 다시 읽는 변환기 */
@SmallTest
class StringListConverterSmallTest {
    private final StringListConverter converter = new StringListConverter();

    @Test
    void storesNullAndEmptyListsAsEmptyJsonArray() {
        assertThat(converter.convertToDatabaseColumn(null)).isEqualTo("[]");
        assertThat(converter.convertToDatabaseColumn(List.of())).isEqualTo("[]");
    }

    @Test
    void roundTripsKoreanWordsWithCommasAndQuotes() {
        List<String> words = List.of("유자", "비 오는 날", "쉼표, 포함", "따옴표 \"포함\"");

        String stored = converter.convertToDatabaseColumn(words);

        assertThat(converter.convertToEntityAttribute(stored)).containsExactlyElementsOf(words);
    }

    @Test
    void readsNullOrBlankColumnAsEmptyMutableList() {
        List<String> fromNull = converter.convertToEntityAttribute(null);
        List<String> fromBlank = converter.convertToEntityAttribute("  ");

        assertThat(fromNull).isEmpty();
        assertThat(fromBlank).isEmpty();
        fromNull.add("추가 가능");
        assertThat(fromNull).containsExactly("추가 가능");
    }

    @Test
    void rejectsCorruptedColumn() {
        assertThatThrownBy(() -> converter.convertToEntityAttribute("[\"깨진 값"))
                .isInstanceOf(IllegalStateException.class);
    }
}
