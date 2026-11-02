package com.codedojo.common.model;

import com.codedojo.question.browse.model.dto.QuestionListItemVO;
import com.codedojo.question.browse.model.dto.TagVO;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Redis Cache 使用 GenericJackson2JsonRedisSerializer 反序列化缓存值。
 * PageResult 需要可被 Jackson 构造；TagVO 列表以数组形式缓存，避免根 List 丢失类型信息。
 */
class PageResultTest {

    private final GenericJackson2JsonRedisSerializer serializer = new GenericJackson2JsonRedisSerializer();

    @Test
    void pageResultCanRoundTripThroughRedisSerializer() {
        PageResult<QuestionListItemVO> page = new PageResult<>(List.of(), 0, 1, 20);

        byte[] bytes = serializer.serialize(page);
        Object value = serializer.deserialize(bytes);

        assertThat(value).isInstanceOf(PageResult.class);
        PageResult<?> result = (PageResult<?>) value;
        assertThat(result.getTotal()).isZero();
        assertThat(result.getPage()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(20);
    }

    @Test
    void tagListAsArrayCanRoundTripThroughRedisSerializer() {
        TagVO tag = new TagVO();
        tag.setId(1L);
        tag.setName("数组");
        tag.setSlug("array");
        tag.setCount(2);

        byte[] bytes = serializer.serialize(new TagVO[]{tag});
        Object value = serializer.deserialize(bytes);

        assertThat(value).isInstanceOf(TagVO[].class);
        TagVO[] tags = (TagVO[]) value;
        assertThat(tags).hasSize(1);
        assertThat(tags[0].getName()).isEqualTo("数组");
    }
}
