package com.xiaoce.zhiguang.knowpost.annotation;

import java.lang.annotation.*;

/**
 * DelayedDoubleDelete 注解类
 * <p>

 * 该注解用于实现延迟双删机制，常用于缓存与数据库同步的场景
 * 1.先写延迟双删的注解，用于标记需要进行延迟双删的方法
 *
 * @author 小策
 * @date 2026/2/7 22:29
 */
@Target({ElementType.METHOD}) // 注解可以应用于方法上
@Retention(RetentionPolicy.RUNTIME) // 注解在运行时保留
@Documented // 注解会被包含在JavaDoc中
public @interface DelayedDoubleDelete {
    /**
     * 缓存 id 的 SpEL 表达式
     * 必须动态解析，因为每个文章 ID 不一样
     */
    String id();

    /**
     * 延迟时间（毫秒），默认 500ms
     */
    long delay() default 500;
}
