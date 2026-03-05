package com.xiaoce.zhiguang.knowpost.controller;

import com.xiaoce.zhiguang.knowpost.domain.dto.DescriptionSuggestRequest;
import com.xiaoce.zhiguang.knowpost.domain.vo.DescriptionSuggestResponse;
import com.xiaoce.zhiguang.llm.service.IKnowPostDescriptionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * KnowPostAiController
 * <p>
 * 该类是AI知识发布控制器，负责处理与AI知识相关的请求和响应。
 * 主要功能包括：知识发布、编辑、查询等操作，是系统中知识模块的核心控制类。
 * <p>
 * TODO: 请在此处简要描述类的功能
 *
 * @author 小策
 * @date 2026/2/8 15:43
 */
@RestController
//produces = MediaType.APPLICATION_JSON_VALUE 这个 Controller 向外承诺：“我这就只生产 JSON 格式的数据，别的格式（像 HTML、XML）我不做
//默认返回json，可以不加这个注释，但是写对外开放接口（Open API）
// 银行金融系统：建议加。为了接口的严谨性，明确拒绝不支持的格式，避免潜在的解析漏洞或歧义。
@RequestMapping(path = "/api/v1/knowposts", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@Validated
@Tag(name = "AI知识发布控制器", description = "该类是AI知识发布控制器，负责处理与AI知识相关的请求和响应。")
public class KnowPostAiController {
    private final IKnowPostDescriptionService descriptionService;
    /**
     * 生成不超过 50 字的知文描述。
     * 需要鉴权（默认策略），防止匿名滥用。
     */
    @PostMapping(path = "/description/suggest", consumes = MediaType.APPLICATION_JSON_VALUE)
    public DescriptionSuggestResponse suggest(@Valid @RequestBody DescriptionSuggestRequest req) {
        String desc = descriptionService.generateDescription(req.content());
        return new DescriptionSuggestResponse(desc);
    }


}
