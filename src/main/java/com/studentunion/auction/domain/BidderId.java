package com.studentunion.auction.domain;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.relational.core.mapping.Column;

import com.studentunion.shared.domain.EntityId;

/** 场次对最高出价账号的强类型引用，身份资料由 identity 的公开查询端口取得。 */
public record BidderId(@Column("highest_bidder_user_id") UUID value) implements EntityId<UUID> {
    /** @throws NullPointerException 会员标识为空 */
    public BidderId {
        Objects.requireNonNull(value, "竞拍会员标识不能为空");
    }
}
