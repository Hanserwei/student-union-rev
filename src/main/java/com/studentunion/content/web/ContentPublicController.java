package com.studentunion.content.web;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.content.application.ContentQueryService;
import com.studentunion.content.application.view.FaqView;
import com.studentunion.content.application.view.NoticeView;
import com.studentunion.content.application.view.editorial.AnnouncementCard;
import com.studentunion.content.application.view.editorial.AnnouncementDetail;
import com.studentunion.content.application.view.editorial.EntertainmentChannel;
import com.studentunion.content.application.view.editorial.EntertainmentDetail;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.city.CityContextHolder;

/** C 端站点内容只读入口，显式传递路由城市和经过边界验证的查询参数。 */
@RestController
@RequestMapping("/api/v1/public")
class ContentPublicController {
    private final ContentQueryService content;

    ContentPublicController(ContentQueryService content) {
        this.content = content;
    }

    @GetMapping("/notices/active")
    List<NoticeView> notices() {
        return content.notices(CityContextHolder.requireCurrentCity());
    }

    @GetMapping("/announcements")
    PageResult<AnnouncementCard> announcements(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return content.announcements(CityContextHolder.requireCurrentCity(), PageParameters.of(page, size));
    }

    @GetMapping("/announcements/{id}")
    AnnouncementDetail announcement(@PathVariable UUID id) {
        return content.announcement(CityContextHolder.requireCurrentCity(), id);
    }

    @GetMapping("/faqs")
    List<FaqView> faqs(@RequestParam(required = false) @Nullable String q) {
        return content.faqs(CityContextHolder.requireCurrentCity(), q);
    }

    @GetMapping("/entertainments")
    EntertainmentChannel entertainments(
            @Parameter(description = "ALL 或省略时返回全部分类", schema = @Schema(allowableValues =
                    {"ALL", "ZHUALONGJIN", "BANTAO", "SILICONE_DOLL", "PRIVATE_CINEMA", "VPN", "OUTCALL"}))
            @RequestParam(defaultValue = "ALL") String category, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return content.entertainments(CityContextHolder.requireCurrentCity(), category(category),
                PageParameters.of(page, size));
    }

    @GetMapping("/entertainments/{id}")
    EntertainmentDetail entertainment(@PathVariable UUID id) {
        return content.entertainment(CityContextHolder.requireCurrentCity(), id);
    }

    private static @Nullable EntertainmentCategory category(String value) {
        if ("ALL".equals(value)) {
            return null;
        }
        try {
            return EntertainmentCategory.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "未知的娱乐栏目分类");
        }
    }
}
