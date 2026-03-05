package com.xiaoce.zhiguang.common.utils;

import java.util.Collection;
import java.util.Map;

/**
 * 集合工具类
 * 用于安全地判断集合、Map、数组是否为空
 *
 * @author 小策
 */
public class CollectionUtil {

    /**
     * 私有构造方法，防止被实例化
     */
    private CollectionUtil() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    // ================== 1. Collection (List, Set) 判断 ==================

    /**
     * 判断 Collection 是否为空 (null 或 size==0)
     *
     * @param collection 集合 (List, Set 等)
     * @return true: 集合为 null 或不包含元素
     */
    public static boolean isEmpty(Collection<?> collection) {
        return collection == null || collection.isEmpty();
    }

    /**
     * 判断 Collection 是否非空 (不为 null 且 size>0)
     *
     * @param collection 集合
     * @return true: 集合不为 null 且包含至少一个元素
     */
    public static boolean isNotEmpty(Collection<?> collection) {
        return !isEmpty(collection);
    }

    // ================== 2. Map 判断 ==================

    /**
     * 判断 Map 是否为空 (null 或 size==0)
     *
     * @param map Map 对象
     * @return true: Map 为 null 或不包含键值对
     */
    public static boolean isEmpty(Map<?, ?> map) {
        return map == null || map.isEmpty();
    }

    /**
     * 判断 Map 是否非空
     *
     * @param map Map 对象
     * @return true: Map 不为 null 且包含至少一个键值对
     */
    public static boolean isNotEmpty(Map<?, ?> map) {
        return !isEmpty(map);
    }

    // ================== 3. 数组判断 (可选，增强功能) ==================

    /**
     * 判断数组是否为空 (null 或 length==0)
     *
     * @param array 数组
     * @return true: 数组为 null 或长度为 0
     */
    public static <T> boolean isEmpty(T[] array) {
        return array == null || array.length == 0;
    }

    /**
     * 判断数组是否非空
     *
     * @param array 数组
     * @return true: 数组不为 null 且长度大于 0
     */
    public static <T> boolean isNotEmpty(T[] array) {
        return !isEmpty(array);
    }
}