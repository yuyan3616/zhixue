package com.xiaoce.zhiguang.common.config.ThreadPool;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * ThreadPoolConfig
 * <p>
 * 线程池配置
 *
 * @author 小策
 * @date 2026/2/7 10:36
 */
@Configuration
public class ThreadPoolConfig {
    @Bean(name = "taskExecutor")
    public ThreadPoolTaskExecutor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        // 核心员工：10个。平时哪怕没事干，这10个人也待命。
        executor.setCorePoolSize(10);

        // 最大员工：50个。如果10个人忙不过来，且排队排满了，最多扩招到50人。
        executor.setMaxPoolSize(50);

        // 候工室（队列）：200个。核心员工忙不过来时，新任务先在这里排队。
        executor.setQueueCapacity(200);

        // 临时工寿命：30秒。扩招的那40个人（50-10），如果30秒没活干，就撤职。
        executor.setKeepAliveSeconds(30);

        // 员工工牌前缀：查日志时，看到 NoteExecutor- 开头的就知道是这个池子干的活。
        executor.setThreadNamePrefix("NoteExecutor-");

        // 拒绝策略：排队排满、人也招满了怎么办？
        // CallerRunsPolicy：谁派的任务谁自己去干（通常是主线程），这叫“反向压制”。
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());

        // 【高级配置】优雅停机：
        // 关机时，是否等待任务干完？true。
        executor.setWaitForTasksToCompleteOnShutdown(true);
        // 最多等多久？60秒。哪怕任务没干完，60秒后也强制关机。
        executor.setAwaitTerminationSeconds(60);

        executor.initialize();
        return executor;
    }
}
