package com.studentunion.report.web.review;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.report.domain.review.ReportApprovalDecision;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("审批表单逐项转换为人工核验结论")
class ApprovalRequestTests {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @ParameterizedTest
    @ValueSource(strings = {"adultVerified", "contentLawful", "publicationAuthorized"})
    @DisplayName("任一必需确认未勾选时合规结论不成立")
    void requiresEveryConfirmation(String unchecked) {
        ObjectNode form = validForm().put(unchecked, false);

        ReportApprovalDecision decision = JSON.treeToValue(form, ApprovalRequest.class).toDecision();

        assertThat(decision.complianceVerified()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true"})
    @DisplayName("私有凭证和实拍奖励分别保留各自的确认结果")
    void separatesEvidenceAndReward(boolean evidence, boolean bonus) {
        ObjectNode form = validForm().put("evidenceVerified", evidence).put("authorizedMediaBonus", bonus);

        ReportApprovalDecision decision = JSON.treeToValue(form, ApprovalRequest.class).toDecision();

        assertThat(decision.evidenceVerified()).isEqualTo(evidence);
        assertThat(decision.authorizedMediaBonus()).isEqualTo(bonus);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("公开署名仅随明确授权进入审核决定")
    void requiresSignatureConsent(boolean authorized) {
        ObjectNode form = validForm()
                .put("publicVerifierLabel", "核验小组").put("publicSignatureAuthorized", authorized);

        ReportApprovalDecision decision = JSON.treeToValue(form, ApprovalRequest.class).toDecision();

        assertThat(decision.publicVerifierLabel()).isEqualTo(authorized ? "核验小组" : null);
    }
    private static ObjectNode validForm() {
        return JSON.createObjectNode()
                .put("adultVerified", true)
                .put("contentLawful", true)
                .put("publicationAuthorized", true)
                .put("evidenceVerified", false)
                .put("authorizedMediaBonus", false)
                .put("publicSignatureAuthorized", false)
                .put("expectedVersion", 0);
    }
}
