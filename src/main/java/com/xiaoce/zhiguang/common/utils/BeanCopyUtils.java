package com.xiaoce.zhiguang.common.utils;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 *
 * <p>
 * 解决了 Spring 原生 BeanUtils 无法直接拷贝 List 和无法忽略 Null 值的问题。
 *
 * @author 小策
 */
public class BeanCopyUtils {

    /**
     * 单个对象拷贝
     *
     * @param source      源对象
     * @param targetClass 目标对象的 Class
     * @param <V>         目标对象类型
     * @return 目标对象实例
     */
    public static <V> V copy(Object source, Class<V> targetClass) {
        if (source == null) {
            return null;
        }
        try {
            // 1. 创建目标对象实例
            V target = targetClass.getDeclaredConstructor().newInstance();
            // 2. 拷贝属性
            BeanUtils.copyProperties(source, target);
            return target;
        } catch (Exception e) {
            throw new RuntimeException("Bean copy failed", e);
        }
    }

    /**
     * 列表拷贝 (最常用的功能！)
     *
     * @param sourceList  源列表
     * @param targetClass 目标对象的 Class
     * @param <V>         目标对象类型
     * @return 目标列表
     */
    public static <V> List<V> copyList(List<?> sourceList, Class<V> targetClass) {
        if (sourceList == null || sourceList.isEmpty()) {
            return new ArrayList<>();
        }
        // 使用 Stream 流进行批量转换
        return sourceList.stream()
                .map(item -> copy(item, targetClass))
                .collect(Collectors.toList());
    }

    /**
     * 拷贝属性，但忽略源对象中的 null 值
     * <p>
     * 场景：用户修改个人资料，只传了 nickname，没传 email。
     * 如果直接用 copyProperties，email 会被覆盖成 null。
     * 用这个方法，email 会保持原来的值不变。
     *
     * @param source 源对象 (前端传来的 DTO)
     * @param target 目标对象 (数据库查出来的 Entity)
     */
    public static void copyIgnoreNull(Object source, Object target) {
        BeanUtils.copyProperties(source, target, getNullPropertyNames(source));
    }

    /**
     * 获取对象中属性值为 null 的属性名集合
     */
    private static String[] getNullPropertyNames(Object source) {
        final BeanWrapper src = new BeanWrapperImpl(source);
        java.beans.PropertyDescriptor[] pds = src.getPropertyDescriptors();

        Set<String> emptyNames = new HashSet<>();
        for (java.beans.PropertyDescriptor pd : pds) {
            // 获取属性值，如果是 null 则加入集合
            Object srcValue = src.getPropertyValue(pd.getName());
            if (srcValue == null) {
                emptyNames.add(pd.getName());
            }
        }
        String[] result = new String[emptyNames.size()];
        return emptyNames.toArray(result);
    }
}