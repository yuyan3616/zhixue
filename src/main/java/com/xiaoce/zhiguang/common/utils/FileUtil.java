package com.xiaoce.zhiguang.common.utils;

/**
 * FileUtil
 * <p>
 * 文件处理工具类
 *
 * @author 小策
 * @date 2026/1/20 14:36
 */
public class FileUtil {
    /**
     * 根据给定的扩展名、内容类型和场景来规范化文件扩展名
     * @param ext 原始扩展名，可能为null或空
     * @param contentType 内容类型，如"text/html"、"image/jpeg"等
     * @param scene 使用场景，如"knowpost_content"等
     * @return 规范化后的文件扩展名，确保以点号开头
     */
    public static String normalizeExt(String ext, String contentType, String scene) {
        // 如果扩展名不为null且不是空白字符串，则进行处理
        if (ext != null && !ext.isBlank()) {
            // 如果扩展名已以点号开头，直接返回；否则添加点号后返回
            return ext.startsWith(".") ? ext : "." + ext;
        }
        //如果前端没传后缀（ext 是空的），代码就会根据 “业务场景 (scene)” 和 “文件类型 (contentType)” 来自动决定后缀。
        // 处理"knowpost_content"场景下的扩展名映射
        if ("knowpost_content".equals(scene)) {
            return switch (contentType) {
                case "text/markdown" -> ".md";   // 如果是 Markdown 格式
                case "text/html" -> ".html";     // 如果是 HTML 网页格式
                case "text/plain" -> ".txt";     // 如果是 纯文本
                case "application/json" -> ".json"; // 如果是 JSON 数据
                default -> ".bin";               // 都不认识，就给个 .bin (二进制文件)
            };
        } else {
            return switch (contentType) {
                case "image/jpeg" -> ".jpg";     // JPEG 图片
                case "image/png" -> ".png";      // PNG 图片
                case "image/webp" -> ".webp";    // WebP 图片
                default -> ".img";               // 都不认识，给个默认 .img
            };
        }
    }
}
