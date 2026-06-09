package com.tianji.promotion.utils;

import com.tianji.common.utils.BooleanUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.concurrent.TimeUnit;

@RequiredArgsConstructor
public class redisLock {

    private final String key;
    private final StringRedisTemplate redisTemplate;

    // 获取锁
    public Boolean tryLock(Long time, TimeUnit unit){
        String thread = Thread.currentThread().getName();
        Boolean islock = redisTemplate.opsForValue().setIfAbsent(key, thread, time, unit);
        return BooleanUtils.isTrue(islock);
    }

    // 释放锁
    public void delLock(){
        redisTemplate.delete(key);
    }

}
