package com.xiaoce.zhiguang.common.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * OutboxMessageUtil
 * <p>
 *
 *
 * @author 小策
 * @date 2026/2/5 16:31
 */
public class OutboxMessageUtil {
    /**
     * 工具类禁止实例化。
     */
    private OutboxMessageUtil() {
    }

    /**
     * 从 Canal 消息中提取 outbox 表的变更行。
     *
     * <p>仅处理：</p>
     * <ul>
     *   <li>table = outbox</li>
     *   <li>type ∈ {INSERT, UPDATE}</li>
     *   <li>data 为数组（每个元素是一行记录的列集合）</li>
     * </ul>
     *
     * @param objectMapper Jackson 解析器
     * @param message      Canal JSON 消息
     * @return outbox 行数组；不匹配或解析失败返回空列表
     */
    public static List<JsonNode> extractRows(ObjectMapper objectMapper, String message) {
        try {
            // 1. 将字符串消息解析为 JSON 树结构
            JsonNode root = objectMapper.readTree(message);

            // 2. 校验表名：必须存在且为 "outbox"
            JsonNode table = root.get("table");
            if (table == null || !"outbox".equals(table.asText())) {
                return Collections.emptyList();
            }

            // 3. 校验操作类型：必须为 INSERT 或 UPDATE (忽略 DELETE)
            JsonNode type = root.get("type");
            if (type == null || (!"INSERT".equals(type.asText()) && !"UPDATE".equals(type.asText()))) {
                return Collections.emptyList();
            }

            // 4. 校验并提取 data 字段：必须存在且为数组格式
            JsonNode data = root.get("data");
            if (data == null || !data.isArray()) {
                return Collections.emptyList();
            }

            // 5. 将 data 数组中的每一行数据添加到列表中返回
            List<JsonNode> rows = new ArrayList<>();
            data.forEach(rows::add);
            return rows;
        } catch (Exception e) {
            // 6. 发生任何解析异常（如 JSON 格式错误），静默返回空列表，防止中断消费流程
            return Collections.emptyList();
        }
    }
}
