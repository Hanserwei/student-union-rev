package com.studentunion.region.application.admin;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.concurrent.DelegatingSecurityContextCallable;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.region.application.RegionAudit;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.order.testsupport.OrderEndpoint;
import com.studentunion.shared.order.testsupport.OrderEndpointContract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = {
        "TRUNCATE city, admin_audit_log CASCADE",
        "INSERT INTO city(code,name,site_domain) VALUES ('cd','成都','cd.example.org'),('cq','重庆','cq.example.org')"
})
@DisplayName("地区展示顺序")
class RegionOrderPersistenceTests extends OrderEndpointContract {
    private static final OrderEndpoint CITIES = new OrderEndpoint("city", "regions/cities",
            "regions/cities/order", RegionAudit.CITIES_REORDERED.code(), """
                {"name":"{name}","code":"{name}","siteDomain":"{name}.example.org","enabled":true}
                """, "{}");
    private static final OrderEndpoint DISTRICTS = new OrderEndpoint("district", "regions/cities/cd/districts",
            "regions/cities/cd/districts/order", RegionAudit.DISTRICTS_REORDERED.code(), """
                {"code":"{name}","name":"{name}","enabled":true}
                """, "{}");

    @Autowired
    RegionAdminService writes;

    static List<OrderEndpoint> endpoints() {
        return List.of(CITIES, DISTRICTS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cq", "absent"})
    @DisplayName("行政区的排序路径指向其他或不存在的城市时返回 404")
    void rejectsForeignDistrict(String city) throws Exception {
        ObjectNode district = createItem(DISTRICTS, "aa", 9);

        write(patch(ADMIN + "regions/cities/{city}/districts/order", city), batch(DISTRICTS, district))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("行政区追加仅参考当前城市，空列表从零开始")
    void appendInEmptyCity() throws Exception {
        jdbc.sql(
                "INSERT INTO district(id, city_code, code, name, sort_order) VALUES (gen_random_uuid(), 'cq', 'x', '旧区', 90)")
                .update();

        ObjectNode district = createItem(DISTRICTS, "aa", null);

        assertThat(stored(DISTRICTS, district, "sort_order")).isZero();
    }

    @Test
    @DisplayName("两笔并发省略序号的创建在空行政区列表中取得不同的连续位置")
    void concurrentAppends() throws Exception {
        var start = new CyclicBarrier(2);
        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Integer> first = workers.submit(appendDistrict("aa", start));
            Future<Integer> second = workers.submit(appendDistrict("bb", start));

            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(0, 1);
        }
    }

    private Callable<Integer> appendDistrict(String code, CyclicBarrier start) {
        return new DelegatingSecurityContextCallable<>(() -> {
            start.await(5, TimeUnit.SECONDS);
            return writes.createDistrict(new CityCode("cd"), code, code, true, null, null).sortOrder();
        });
    }

    @Test
    @DisplayName("末尾序号已达整数上限时追加返回冲突")
    void refusesOverflow() throws Exception {
        createItem(DISTRICTS, "aa", Integer.MAX_VALUE);

        write(post(ADMIN + DISTRICTS.resource()), object(DISTRICTS.fields().replace("{name}", "bb")))
                .andExpect(status().isConflict());
    }
}
