package com.xiaoce.zhiguang.counter.controller;

import com.xiaoce.zhiguang.counter.domain.vo.CountsResponse;
import com.xiaoce.zhiguang.counter.schema.CounterSchema;
import com.xiaoce.zhiguang.counter.service.impl.CounterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * CounterController
 * <p>
 * 用于计数相关controller
 *
 * @author 小策
 * @date 2026/1/27 13:35
 */
@RestController("/api/v1/counter")
@RequiredArgsConstructor
@Validated
@Tag(name = "计数模块", description = "用于计数相关控制器")
public class CounterController {
    private final CounterService counterService;

    @GetMapping("/{etype}/{eid}")
    @Operation(
            summary = "获取计数",
            description = "根据实体类型和实体ID获取计数",
            responses = {
                  @ApiResponse(description = "成功", responseCode = "200"),
                  @ApiResponse(description = "服务器内部错误", responseCode = "500")
        })
    public ResponseEntity<CountsResponse> getCounts(@PathVariable("etype") String entityType,
                                                    @PathVariable("eid") String entityId,
                                                    @RequestParam(value = "metrics", required = false) String metricsStr) {
        List<String> metrics;
        if (metricsStr == null || metricsStr.isBlank()) {
            //如果为空，则查全部
            metrics = new ArrayList<>(CounterSchema.SUPPORTED_METRICS);
        }else {
            metrics = Arrays.stream(metricsStr.split(","))
                    .map(String::trim)
                    .filter(CounterSchema.SUPPORTED_METRICS::contains)
                    .toList();
        }
        Map<String, Long> counts = counterService.getCounts(entityType, entityId, metrics);
        return ResponseEntity.ok(CountsResponse.of(entityType, entityId, counts));
    }

}
