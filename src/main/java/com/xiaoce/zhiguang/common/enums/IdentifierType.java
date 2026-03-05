package com.xiaoce.zhiguang.common.enums;

/**
 * 账号标识类型枚举。
 * <p>
 * 这个枚举类定义了系统支持的所有登录/注册账号类型。
 * 目前支持：手机号 (PHONE) 和 邮箱 (EMAIL)。
 * <p>
 * 它的核心作用是：把前端传过来的字符串（比如 "mobile" 或 "email"），
 * 翻译成 Java 内部能识别的标准化对象。
 */
public enum IdentifierType {

    /**
     * 代表手机号类型。
     */
    PHONE,

    /**
     * 代表电子邮箱类型。
     */
    EMAIL;

    /**
     * 静态辅助方法：将字符串转换为枚举对象。
     * <p>
     * 场景：前端传 JSON 数据时，类型通常是字符串 "phone" 或 "email"。
     * 后端需要把它变成 IdentifierType 对象才能存入数据库或进行逻辑判断。
     *
     * @param value 前端传入的类型字符串（例如 "phone", "mobile", "email"）
     * @return 对应的 IdentifierType 枚举实例
     * @throws IllegalArgumentException 如果传入了 null 或者系统不支持的类型
     */
    public static IdentifierType fromString(String value) {
        // 1. 防御性编程：如果传个 null 进来，直接报错，防止后面报空指针异常
        if (value == null) {
            throw new IllegalArgumentException("identifier type required");
        }

        // 2. 使用新版 Switch 语法 (Java 12+ 特性) 进行匹配
        // .toLowerCase(): 先把字符串全转成小写。这样前端传 "Phone", "PHONE", "phone" 都能识别，容错率高。
        return switch (value.toLowerCase()) {
            // 3. 灵活匹配：不管前端传 "phone" 还是 "mobile"，都认为是 PHONE 类型
            case "phone", "mobile" -> PHONE;

            // 4. 标准匹配：传 "email" 则对应 EMAIL 类型
            case "email" -> EMAIL;

            // 5. 兜底逻辑：如果传了 "wechat" 之类还没支持的类型，直接报错
            default -> throw new IllegalArgumentException("Unsupported identifier type: " + value);
        };
    }
}