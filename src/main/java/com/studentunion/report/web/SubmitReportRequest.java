package com.studentunion.report.web;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.report.domain.form.ReportContent;

/** 仅接受填写页的体验及认领材料；作者、审核结论与奖励资格取自服务端。 */
record SubmitReportRequest(@NotBlank String experienceText, @NotNull Integer valueRating, @NotNull Integer recommendationRating,
        @Nullable String weightLabel, @Nullable String heightLabel, @NotBlank String ageBracket, @Nullable String bodyTypeLabel,
        @Nullable String photoSimilarityLabel, @Nullable List<@NotNull String> serviceItems,
        @Nullable Boolean anonymous, @Nullable List<@NotNull @Valid ReviewEvidenceClaim> evidences) {

    ReportContent content() {
        return new ReportContent(experienceText, valueRating, recommendationRating, heightLabel, ageBracket, bodyTypeLabel,
                photoSimilarityLabel, serviceItems == null ? List.of() : serviceItems, weightLabel);
    }

    List<ReviewEvidenceClaim> claims() {
        return evidences == null ? List.of() : List.copyOf(evidences);
    }
}
