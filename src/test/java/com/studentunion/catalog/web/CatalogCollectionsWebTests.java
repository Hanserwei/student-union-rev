package com.studentunion.catalog.web;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.catalog.application.collection.CollectionCard;
import com.studentunion.catalog.application.collection.CollectionDetail;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicCollectionsController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("同城专区入口、详情与翻页")
class CatalogCollectionsWebTests {

    private static final CityCode CD = new CityCode("cd");
    private static final String BASE = "/api/v1/public/collections";
    private static final CollectionCard CARD = new CollectionCard("demo", "导览", "双语导览", null, 1, 0);

    @Autowired MockMvc mvc;
    @MockitoBean CatalogQueries catalog;

    @Test
    @DisplayName("入口按专题返回命中数")
    void collections() throws Exception {
        given(catalog.collections(CD)).willReturn(List.of(CARD));

        mvc.perform(get(BASE)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("demo"))
                .andExpect(jsonPath("$[0].matchingCount").value(0));
    }

    @Test
    @DisplayName("详情保留专题说明和首屏空态")
    void detail() throws Exception {
        PageQuery page = PageQuery.of(0);
        given(catalog.collection(CD, "demo", page)).willReturn(new CollectionDetail(CARD, new PageResult<>(List.of(), page, 0)));

        mvc.perform(get(BASE + "/demo")).andExpect(status().isOk())
                .andExpect(jsonPath("$.collection.title").value("导览"))
                .andExpect(jsonPath("$.listings.items").isEmpty());
    }

    @Test
    @DisplayName("专题列表可单独请求下一页")
    void listings() throws Exception {
        PageQuery page = PageQuery.of(1, 2);
        given(catalog.collection(CD, "demo", page)).willReturn(new CollectionDetail(CARD, new PageResult<>(List.of(), page, 0)));

        mvc.perform(get(BASE + "/demo/listings").param("page", "1").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.query.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
