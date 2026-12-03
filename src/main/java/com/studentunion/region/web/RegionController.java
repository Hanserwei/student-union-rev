package com.studentunion.region.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.region.DistrictSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.region.application.CityDirectory;
import com.studentunion.region.application.RegionDirectoryQuery;
import com.studentunion.region.web.dto.RegionChoice;
import com.studentunion.region.web.dto.RegionPanel;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
@RequestMapping("/api/v1/public/regions")
class RegionController {

    private final RegionQueryPort regions;
    private final RegionDirectoryQuery directoryQuery;

    RegionController(RegionQueryPort regions, RegionDirectoryQuery directoryQuery) {
        this.directoryQuery = directoryQuery;
        this.regions = regions;
    }

    @GetMapping
    RegionPanel regions() {
        CityDirectory directory = directoryQuery.directory(CityContextHolder.requireCurrentCity());
        return new RegionPanel(directory.current(), directory.cities().stream()
                .map(city -> RegionChoice.from(city, directory.current().cityCode())).toList());
    }

    @GetMapping("/current/districts")
    List<DistrictSummary> districts() {
        return regions.enabledDistricts(CityContextHolder.requireCurrentCity());
    }
}
