package com.tianji.promotion.utils;

import com.tianji.common.exceptions.BizIllegalException;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.lang.annotation.Annotation;

@Aspect
@RequiredArgsConstructor
@Component
public class MyLockAspect implements Ordered {

    private final RedissonClient redissonClient;
    private final MyLockFactory lockFactory;

    @Around("@annotation(Mylock)")
    public Object truLock(ProceedingJoinPoint pjp,MyLock Mylock) throws Throwable {
        //获取锁
        RLock lock = lockFactory.getLock(Mylock.lockType(), Mylock.name());
        Boolean islock = Mylock.lockStartegy().tryLock(lock, Mylock);

        if (!islock){
            return null;
        }
        try {
            // 执行任务
            return pjp.proceed();
        } finally {
            //释放锁
            lock.unlock();
        }
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
