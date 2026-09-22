package com.codedojo.judge.language;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 语言注册表：按名字解析 Language（Spring 自动收集所有 Language bean）。
 * 缺省语言（null/空白）允许回退 Java；未知语言名必须报错，不能静默用错误编译器执行代码。
 */
@Component
public class LanguageRegistry {

    private final Map<String, Language> byName;

    public LanguageRegistry(List<Language> languages) {
        this.byName = languages.stream()
                .collect(Collectors.toMap(language -> language.name().toLowerCase(Locale.ROOT), Function.identity()));
    }

    public Language resolve(String name) {
        if (name == null || name.isBlank()) {
            return byName.get("java");
        }
        Language lang = byName.get(name.toLowerCase(Locale.ROOT));
        if (lang == null) {
            throw new BizException(ErrorCode.INVALID_LANGUAGE, "不支持的语言: " + name);
        }
        return lang;
    }

    public List<Language> all() {
        return List.copyOf(byName.values());
    }
}
