package com.xiaoce.zhiguang.knowpost.annotation;

import com.github.benmanes.caffeine.cache.Cache;
import com.xiaoce.zhiguang.knowpost.domain.vo.KnowPostDetailResponse;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Method;
import java.util.concurrent.Executor;

/**
 * CacheDelayDeleteAspect
 * <p>
 * 延迟双删切面：缓存一致性的“守门员”。
 * 作用：拦截所有加了 @DelayedDoubleDelete 注解的方法，在事务提交后，自动异步延迟删除缓存。
 *
 * @author 小策
 * @date 2026/2/7 22:30
 */
@Aspect // 标记这是一个切面类（拦截器）
@Component // 交给 Spring 管理
@Slf4j
public class CacheDelayDeleteAspect {

    @Resource(name = "stringRedisTemplate")
    private StringRedisTemplate redisTemplate;

    // 注入本地缓存 Caffeine，为了实现多级缓存的一致性清理
    @Resource
    @Qualifier("knowPostDetailCache")
    private Cache<String, KnowPostDetailResponse> localCache;

    // 注入我们之前配置好的自定义线程池
    // 作用：执行 sleep 和 delete 操作，避免阻塞主业务线程
    @Resource(name = "taskExecutor")
    private Executor taskExecutor;

    // SpEL 解析器：用于解析注解里的 "#id" 这种占位符
    private final ExpressionParser parser = new SpelExpressionParser();
    // 参数发现器：用于获取方法参数的名字
    private final ParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();

    // 缓存的版本号（注意：如果 key 规则变了，这里要同步修改）
    private static final int DETAIL_LAYOUT_VER = 1;

    /**
     * 核心拦截逻辑
     * @param point 切点（原本要执行的方法）
     * @param delayedDelete 注解对象（能拿到注解里配的参数，如 delay 时间）
     */
    @Around("@annotation(delayedDelete)")
    public Object around(ProceedingJoinPoint point, DelayedDoubleDelete delayedDelete) throws Throwable {
        // 无前置操作

        // 【执行核心业务】
        // 让 Service 里的 update/delete 方法先执行，拿到返回值
        // 如果这里抛异常，后面的代码不会执行，保证了“更新失败不删缓存”
        Object result = point.proceed();

        // 【后置操作】业务执行成功后，开始准备删缓存
        try {
            //解析 SpEL，获取具体的 ID 值（例如：把 "#dto.id" 解析成 "10086"）
            Object id = parseId(delayedDelete.id(), point);

            // 拼装 Redis 和 Caffeine 里的 Key
            // 注意：这里的 Key 规则必须和 Service 里查询缓存的规则完全一致！
            String finalCacheKey = "knowpost:detail:" + id + ":v" + DETAIL_LAYOUT_VER;

            //判断当前是否在数据库事务中
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                // 情况 A：在事务中 -> 注册回调，等事务提交后再干活
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        // 事务提交成功，交给线程池去异步删除
                        doAsyncDelayDelete(finalCacheKey, delayedDelete.delay());
                    }
                });
            } else {
                // 情况 B：不在事务中 -> 直接交给线程池干活
                // 这种场景较少，通常出现在非事务的写操作中，或者事务配置失效时
                log.warn("当前环境无事务，直接执行延迟删除: {}", finalCacheKey);
                doAsyncDelayDelete(finalCacheKey, delayedDelete.delay());
            }
        } catch (Exception e) {
            // 切面的异常绝不能影响主业务！
            // 比如解析 ID 失败了，或者线程池满了，只记录日志，不能让用户看到“保存失败”
            log.error("AOP 延迟双删处理失败，请手动检查缓存一致性", e);
        }

        return result;
    }

    /**
     * 执行异步延迟删除的实际动作
     * @param cacheKey 要删除的 Key
     * @param delayTime 延迟多少毫秒
     */
    private void doAsyncDelayDelete(String cacheKey, long delayTime) {
        taskExecutor.execute(() -> {
            try {
                // 1. 睡眠（延迟），等待数据库主从同步完成
                if (delayTime > 0) {
                    Thread.sleep(delayTime);
                }
                log.info("AOP 延迟双删执行，清理 Key: {}", cacheKey);
                // 2. 删除 Redis 分布式缓存
                redisTemplate.delete(cacheKey);
                // 3. 删除 Caffeine 本地进程缓存
                localCache.invalidate(cacheKey);

            } catch (InterruptedException e) {
                // 恢复中断状态，规范写法
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.error("AOP 异步删除任务异常", e);
            }
        });
    }

    /**
     * 解析 SpEL 表达式的工具方法
     * 作用：比如注解写的是 @DelayedDoubleDelete(key = "#post.id")
     * 这个方法负责把 "#post.id" 变成具体的数字 "123"
     */
    private Object parseId(String keySpel, ProceedingJoinPoint point) {
        MethodSignature signature = (MethodSignature) point.getSignature();
        Method method = signature.getMethod();
        Object[] args = point.getArgs();

        // 创建上下文，把方法的参数名和参数值对应起来
        EvaluationContext context = new MethodBasedEvaluationContext(
                point.getTarget(), method, args, nameDiscoverer);
        // 解析表达式并取值
        return parser.parseExpression(keySpel).getValue(context);
    }
}