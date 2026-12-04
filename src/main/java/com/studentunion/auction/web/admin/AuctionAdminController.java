package com.studentunion.auction.web.admin;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.auction.application.AuctionAdminService;
import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.application.admin.view.AdminAuctionBid;
import com.studentunion.auction.application.admin.view.AdminAuctionDetail;
import com.studentunion.auction.application.admin.view.AdminAuctionHold;
import com.studentunion.auction.application.admin.view.AdminAuctionStats;
import com.studentunion.auction.application.admin.view.AdminAuctionSummary;
import com.studentunion.auction.application.admin.view.AuctionQualificationEntry;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.infrastructure.admin.AdminAuctionReader;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

/** 场次以全站 UUID 定位，管理路由的角色检查与 CSRF 防护由共享安全过滤链执行。 */
@RestController
@RequestMapping("/api/v1/admin/auctions")
class AuctionAdminController {
    private final AdminAuctionReader reads;
    private final AuctionAdminService writes;
    private final CurrentUserResolver actors;

    AuctionAdminController(AdminAuctionReader reads, AuctionAdminService writes, CurrentUserResolver actors) {
        this.reads = reads;
        this.writes = writes;
        this.actors = actors;
    }

    @GetMapping
    PageResult<AdminAuctionSummary> listAdminAuctions(@RequestParam(required = false) @Nullable AuctionStatus status,
            @RequestParam(required = false) @Nullable Instant from, @RequestParam(required = false) @Nullable Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reads.list(status, from, to, PageParameters.of(page, size));
    }

    @GetMapping("/{auctionId}")
    AdminAuctionDetail adminAuctionDetail(@PathVariable UUID auctionId) {
        return reads.detail(auctionId);
    }

    @GetMapping("/stats")
    @Operation(description = "按实际截止时间统计开放及待结算场次。HELD 持仓总积分为任意精度整数。")
    AdminAuctionStats adminAuctionStats() {
        return reads.stats();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AuctionChangeReceipt createAuction(@Valid @RequestBody AuctionCreation request) {
        return writes.create(request.configuration(), Objects.requireNonNullElse(request.initialStatus(), AuctionStatus.SCHEDULED),
                request.expectedVersion(), actors.resolve());
    }

    @PutMapping("/{auctionId}")
    AuctionChangeReceipt reviseAuction(@PathVariable UUID auctionId, @Valid @RequestBody AuctionRevision request) {
        return writes.revise(auctionId, request.configuration(), request.expectedVersion(), actors.resolve());
    }

    @PostMapping("/{auctionId}/activate")
    AuctionChangeReceipt activateAuction(@PathVariable UUID auctionId, @Valid @RequestBody AuctionVersionRequest request) {
        return writes.activate(auctionId, request.expectedVersion(), actors.resolve());
    }

    @PostMapping("/{auctionId}/cancel")
    AuctionCancellationReceipt cancel(@PathVariable UUID auctionId, @Valid @RequestBody AuctionCancellationRequest request) {
        return writes.cancel(auctionId, request.expectedVersion(), request.reason(), actors.resolve());
    }

    @PostMapping("/{auctionId}/settle")
    AuctionChangeReceipt settleAuction(@PathVariable UUID auctionId, @Valid @RequestBody AuctionVersionRequest request) {
        return writes.settleNow(auctionId, request.expectedVersion(), actors.resolve());
    }

    @GetMapping("/{auctionId}/bids")
    PageResult<AdminAuctionBid> bids(@PathVariable UUID auctionId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reads.bids(auctionId, PageParameters.of(page, size));
    }

    @GetMapping("/{auctionId}/holds")
    PageResult<AdminAuctionHold> holds(@PathVariable UUID auctionId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reads.holds(auctionId, PageParameters.of(page, size));
    }

    @GetMapping("/qualifications")
    PageResult<AuctionQualificationEntry> qualifications(@RequestParam(required = false) @Nullable UUID userId,
            @RequestParam(required = false) @Nullable UUID auctionId, @RequestParam(required = false) @Nullable String qualificationCode,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reads.qualifications(userId, auctionId, qualificationCode, PageParameters.of(page, size));
    }
}
