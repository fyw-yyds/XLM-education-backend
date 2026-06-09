package com.tianji.promotion.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class promotionConfig {

    @Bean
    public Executor GenerateExchangeCodeExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2); // 核心线程池大小
        executor.setMaxPoolSize(5); // 最大线程池大小
        executor.setQueueCapacity(200); // 等待队列
        executor.setThreadNamePrefix("exchange-code-handler-"); // 设置线程名称
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy()); // 拒绝策略
        executor.initialize();
        return executor;
    }

    @Bean
    public Executor discountSolutionExecutor(){
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(12); // 核心线程池大小
        executor.setMaxPoolSize(12); // 最大线程池大小
        executor.setQueueCapacity(999999); // 等待队列
        executor.setThreadNamePrefix("discount-solution-"); // 设置线程名称
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy()); // 拒绝策略
        executor.initialize();
        return executor;
    }
}
