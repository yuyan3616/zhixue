package com.xiaoce.zhiguang.llm.service.impl;

import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import com.xiaoce.zhiguang.llm.service.IKnowPostDescriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.stereotype.Service;
import java.text.Normalizer;

/**
 * KnowPostDescriptionServiceImpl
 * <p>
 *
 * 知识文章描述生成服务实现类
 * 利用 DeepSeek 大模型根据文章正文自动生成简短的中文描述。
 * @author 小策
 * @date 2026/2/8 15:39
 */
@Service
@RequiredArgsConstructor
public class KnowPostDescriptionServiceImpl implements IKnowPostDescriptionService {

    private final ChatClient chatClient;
    /**
     * 生成知识帖摘要的方法
     * @param content 原始内容字符串
     * @return 返回生成的描述字符串，当前实现为返回空字符串
     */
    @Override
    public String generateDescription(String content) {
        //参数校验
        if (content == null || content.trim().isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "正文内容不能为空");
        }
        // 构建系统提示词 (System Prompt)：设定 AI 角色和任务约束
        // 角色：中文文案编辑
        // 任务：生成简洁、有吸引力的中文描述
        // 约束：不超过 50 字，不输出解释，只输出结果
        String system = "你是中文文案编辑。请基于用户提供的知文正文，生成一个中文描述，简洁有吸引力，且不超过50个汉字。不输出解释或多段，只输出结果。";

        // 构建用户提示词 (User Prompt)：传入具体的正文内容
        String user = "正文如下：\n\n" + content + "\n\n请直接给出不超过50字的中文描述。";
        //调用大模型
        try {
            String result = chatClient.prompt()
                    .system(system)
                    .user(user)
                    .options(DeepSeekChatOptions.builder()
                            .model("deepseek-chat")
                            .maxTokens(50)
                            .temperature(0.8)
                            .build())
                    .call()//发起请求
                    .content();// 获取返回的文本内容
            // 对生成结果进行后处理（清洗、截断）并返回
            return postProcess(result);
        } catch (Exception e) {
            // 6. 异常处理：捕获调用过程中的异常并封装为业务异常
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "大模型调用失败: " + e.getMessage());
        }
    }

    /**
     * 对大模型生成的文本进行后处理。
     * 包括标准化、去除换行、去除多余标点以及严格的字数截断。
     * @param text 模型生成的原始文本
     * @return 处理后的文本
     */
    private String postProcess(String text) {
        if (text == null) {
            return "";
        }

        // 文本标准化与清洗
        // NFKC 标准化：统一字符格式（如全角转半角）
        // replaceAll("\r\n|\r|\n", " ")：去除所有换行符，确保是单行文本
        // replaceAll("\\s+", " ")：合并连续的空白字符为一个空格
        // trim()：去除首尾空白
        String t = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replaceAll("\r\n|\r|\n", " ")
                .replaceAll("\\s+", " ")
                .trim();
        // 去除首尾的引号和末尾的标点符号
        // 去除开头和结尾的英文或中文引号
        t = t.replaceAll("^[\"'“”‘’]+|[\"'“”‘’]+$", "")
                // 去除末尾的句号、感叹号、问号、分号等，使描述更像标题
                .replaceAll("[。!！?？；;、]+$", "");
        // 3. 严格截断至 50 字
        int limit = 50;
        // 使用 codePointCount 准确计算字符数（兼容 Emoji 等 Unicode 字符）
        int count = t.codePointCount(0, t.length());

        // 如果字数在限制范围内，直接返回
        if (count <= limit) {
            return t;
        }
        // 如果超长，则按 Code Point 进行截断
        StringBuilder sb = new StringBuilder();
        int i = 0, added = 0;
        // 遍历字符串的 Code Point，直到达到限制数量
        while (i < t.length() && added < limit) {
            int cp = t.codePointAt(i);
            sb.appendCodePoint(cp);
            //普通字符（比如 'a', '1', '中'）：只占 1 个 char 位置。
            //特殊字符（比如 '𝔄', '😭', 或者生僻字 '𠮷'）：因为太复杂，一个位置放不下，需要占 2 个 char 位置。
            i += Character.charCount(cp); // 移动索引（一个 Code Point 可能占 1 或 2 个 char）
            added++;
        }
        return sb.toString();
    }
}
