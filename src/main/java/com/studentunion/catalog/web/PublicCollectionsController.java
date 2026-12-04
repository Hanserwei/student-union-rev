package com.studentunion.catalog.web;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.collection.CollectionCard;
import com.studentunion.catalog.application.collection.CollectionDetail;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.PageParameters;

import static com.studentunion.shared.web.city.CityContextHolder.requireCurrentCity;

/** 当前城市的公开专区入口与专题翻页。 */
@RestController
@RequestMapping("/api/v1/public/collections")
class PublicCollectionsController {

    private final CatalogQueries catalog;

    PublicCollectionsController(CatalogQueries catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    List<CollectionCard> collections() {
        return catalog.collections(requireCurrentCity());
    }

    @Operation(operationId = "getPublicCollection")
    @GetMapping("/{slug}")
    CollectionDetail detail(@PathVariable String slug, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return catalog.collection(requireCurrentCity(), slug, PageParameters.of(page, size));
    }

    @Operation(operationId = "listPublicCollectionListings")
    @GetMapping("/{slug}/listings")
    PageResult<ListingCardResponse> listings(@PathVariable String slug, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return catalog.collection(requireCurrentCity(), slug, PageParameters.of(page, size)).listings();
    }
}
