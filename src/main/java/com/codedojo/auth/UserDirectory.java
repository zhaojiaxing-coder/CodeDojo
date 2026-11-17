package com.codedojo.auth;

import com.codedojo.auth.mapper.AppUserMapper;
import com.codedojo.auth.model.entity.AppUser;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 用户展示名的批量查询。
 *
 * <p>题解、评论这类公开内容要显示作者名，但业务包不该直接摸 {@code app_user}；
 * 这里只暴露「id → 用户名」这一种读法，账号体系内部改了字段也不会漏到题目域。</p>
 */
@Service
public class UserDirectory {

    private final AppUserMapper appUserMapper;

    public UserDirectory(AppUserMapper appUserMapper) {
        this.appUserMapper = appUserMapper;
    }

    /** 查不到的用户不出现在返回里（账号已注销或数据被清理）。 */
    public Map<Long, String> usernames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return appUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getUsername));
    }
}
