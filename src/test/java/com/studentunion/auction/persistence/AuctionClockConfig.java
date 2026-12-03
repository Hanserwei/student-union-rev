package com.studentunion.auction.persistence;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
class AuctionClockConfig {
    @Bean
    @Primary
    AuctionTestClock auctionTestClock() { return new AuctionTestClock(); }
}
