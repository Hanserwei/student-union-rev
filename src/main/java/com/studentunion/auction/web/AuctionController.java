package com.studentunion.auction.web;

import java.util.Objects;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.auction.application.AuctionBiddingService;
import com.studentunion.auction.application.AuctionQueries;
import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.application.browse.LobbyTab;
import com.studentunion.auction.application.browse.MyAuction;
import com.studentunion.auction.application.browse.MyAuctionTab;
import com.studentunion.auction.application.view.AuctionDetail;
import com.studentunion.auction.application.view.BidReceipt;
import com.studentunion.auction.application.view.BidPage;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

@RestController
@RequestMapping("/api/v1")
class AuctionController {
    private final AuctionQueries queries;
    private final AuctionBiddingService bids;
    private final CurrentUserResolver users;

    AuctionController(AuctionQueries queries, AuctionBiddingService bids, CurrentUserResolver users) {
        this.queries = queries;
        this.bids = bids;
        this.users = users;
    }

    @GetMapping("/auctions")
    PageResult<AuctionCard> lobby(@RequestParam(defaultValue = "ACTIVE") LobbyTab tab,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.lobby(tab, PageParameters.of(page, size));
    }

    @Operation(operationId = "getAuctionDetail")
    @GetMapping("/auctions/{auctionId}")
    AuctionDetail detail(@PathVariable UUID auctionId) {
        return queries.detail(auctionId, userId());
    }

    @GetMapping("/auctions/{auctionId}/bids")
    BidPage history(@PathVariable UUID auctionId, @RequestParam(required = false) @Positive @Nullable Long beforeAmount,
            @RequestParam(defaultValue = "20") int size) {
        return queries.bidHistory(auctionId, beforeAmount, PageParameters.of(0, size));
    }

    @PostMapping("/auctions/{auctionId}/bids")
    @ResponseStatus(HttpStatus.CREATED)
    BidReceipt bid(@PathVariable UUID auctionId, @Valid @RequestBody PlaceBidRequest bid) {
        return bids.placeBid(auctionId, userId(), bid.bidAmount());
    }

    @Operation(operationId = "listMyAuctions")
    @GetMapping("/me/auctions")
    PageResult<MyAuction> mine(@RequestParam(defaultValue = "ALL") MyAuctionTab tab,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.mine(userId(), tab, PageParameters.of(page, size));
    }

    private UUID userId() {
        return UUID.fromString(Objects.requireNonNull(users.resolve().principalId()));
    }
}
