package com.studentunion.telegrambot.handler.review;

import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/**
 * 本轮决策的最小业务快照。
 * @param action 驳回报告、撤销合规或撤销核验
 * @param city 读取摘要时已核准的城市，每轮重新授权
 * @param id 报告或档案标识
 * @param version 操作员阅读摘要时的资源版本
 */
record ReviewDecision(ReviewAction action, CityCode city, UUID id, long version) {
    static ReviewDecision restore(JsonNode data) {
        return new ReviewDecision(ReviewAction.from(data.required("action").asString()),
                new CityCode(data.required("city").asString()), UUID.fromString(data.required("id").asString()),
                data.required("version").asLong());
    }

    ObjectNode target() {
        return ReviewKeyboard.target(city, id);
    }

    ObjectNode snapshot() {
        return target().put("version", version).put("action", action.route());
    }

    String label() {
        return switch (action) {
            case REJECT -> "驳回报告";
            case REVOKE_REPORT -> "撤销合规";
            case REVOKE_LISTING, REVOKE_PUBLIC_LISTING -> "撤销核验";
            default -> throw new BusinessException("该审核操作已失效，请重新查看摘要");
        };
    }

    String summary() {
        return label() + " · " + city.value() + " · 版本 " + version + "\n" + id;
    }
}
